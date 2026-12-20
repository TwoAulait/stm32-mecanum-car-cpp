package app.cubeshuttle.remote;

import android.bluetooth.*;
import android.content.Context;
import android.os.SystemClock;
import java.io.IOException;
import java.io.OutputStream;
import java.util.UUID;
import java.util.function.Consumer;

// One outstanding GATT operation. The control thread waits for Android's callback.
final class BleSerial extends OutputStream {
    private static final int CONNECTION_ESTABLISHMENT_FAILED = 0x3E;
    private static final int[] CONNECT_RETRY_DELAYS_MS = {700, 1200, 1800};
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic tx;
    private BluetoothGattCharacteristic rx;
    private BluetoothGattDescriptor subscription;
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private final Consumer<String> telemetry;
    private final StringBuilder incoming = new StringBuilder(112);
    private String failure;
    private int connectionStatus;
    private boolean pending;
    private boolean closed;
    private final BluetoothTrace trace;

    BleSerial(BluetoothTrace trace, Consumer<String> telemetry) {
        this.trace = trace;
        this.telemetry = telemetry;
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            synchronized (BleSerial.this) {
                if (g != gatt) return;
                trace.add("GATT 连接回调 status=" + status + " state=" + state);
                if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                    if (failure == null) {
                        connectionStatus = status;
                        fail("BLE 已断开，状态 " + status);
                    }
                } else if (state == BluetoothProfile.STATE_CONNECTED) {
                    g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
                    if (!g.discoverServices()) fail("无法启动服务发现");
                }
            }
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            synchronized (BleSerial.this) {
                if (g != gatt) return;
                trace.add("GATT 服务发现回调 status=" + status + "，服务数=" + g.getServices().size());
                if (status != 0) { fail("服务发现失败 " + status); return; }
                StringBuilder found = new StringBuilder();
                for (BluetoothGattService s : g.getServices()) {
                    for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                        int flags = c.getProperties();
                        if ((flags & (BluetoothGattCharacteristic.PROPERTY_WRITE |
                                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) == 0) continue;
                        String id = c.getUuid().toString();
                        found.append(id).append(" ");
                        if (serialPair(s.getUuid().toString(), id)) {
                            tx = c;
                            trace.add("GATT 串口特征 " + s.getUuid() + " / " + id);
                            tx.setWriteType((flags & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ?
                                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT :
                                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
                            subscribe(g, s);
                            BleSerial.this.notifyAll();
                            return;
                        }
                    }
                }
                fail("未识别 BLE 串口，可写特征 " + found);
            }
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            synchronized (BleSerial.this) {
                if (g != gatt || c != tx) return;
                if (status != 0) fail("BLE 写入失败 " + status);
                pending = false;
                BleSerial.this.notifyAll();
            }
        }
        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            synchronized (BleSerial.this) {
                if (g != gatt || d != subscription) return;
                subscription = null;
                trace.add("BLE 轮速通知订阅 status=" + status);
                if (status != BluetoothGatt.GATT_SUCCESS) rx = null;
                BleSerial.this.notifyAll();
            }
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            receive(g, c, c.getValue());
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            receive(g, c, value);
        }
    };

    private void subscribe(BluetoothGatt g, BluetoothGattService service) {
        String writeId = tx.getUuid().toString();
        String notifyId = writeId.startsWith("0000fff2") ? writeId.replace("0000fff2", "0000fff1")
                : writeId.startsWith("6e400002") ? writeId.replace("6e400002", "6e400003") : writeId;
        rx = service.getCharacteristic(UUID.fromString(notifyId));
        int flags = rx == null ? 0 : rx.getProperties();
        BluetoothGattDescriptor d = rx == null ? null : rx.getDescriptor(CCCD);
        boolean notify = (flags & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0;
        boolean indicate = (flags & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0;
        if (d == null || (!notify && !indicate) || !g.setCharacteristicNotification(rx, true)) {
            trace.add("BLE 串口没有可订阅的回传特征 " + notifyId);
            rx = null;
            return;
        }
        d.setValue(notify ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                          : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE);
        subscription = d;
        if (!g.writeDescriptor(d)) {
            trace.add("安卓未接受 BLE 回传订阅");
            subscription = null;
            rx = null;
        }
    }

    private synchronized void receive(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] data) {
        if (g != gatt || c != rx || data == null) return;
        for (byte value : data) {
            if (value == '@') {
                incoming.setLength(0);
                incoming.append('@');
            } else if (value == '\n') {
                if (incoming.length() > 0) telemetry.accept(incoming.toString());
                incoming.setLength(0);
            } else if (incoming.length() > 0) {
                // 与固件的 208 字节发送缓冲区相匹配。
                if (incoming.length() >= 207) incoming.setLength(0);
                else if (value != '\r') incoming.append((char) (value & 0xff));
            }
        }
    }

    private static boolean serialPair(String service, String id) {
        String tail = "-0000-1000-8000-00805f9b34fb";
        return (service.equals("0000ffe0" + tail) && id.equals("0000ffe1" + tail))
                || (service.equals("0000fff0" + tail) && id.equals("0000fff2" + tail))
                || (service.equals("6e400001-b5a3-f393-e0a9-e50e24dcca9e") &&
                    id.equals("6e400002-b5a3-f393-e0a9-e50e24dcca9e"));
    }

    synchronized void open(Context context, BluetoothDevice device) throws IOException, InterruptedException {
        int maxAttempts = CONNECT_RETRY_DELAYS_MS.length + 1;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (closed) throw new IOException("已取消连接");
            try {
                trace.add("GATT 连接尝试 " + attempt + "/" + maxAttempts);
                connectOnce(context, device);
                return;
            } catch (IOException error) {
                if (closed || Thread.currentThread().isInterrupted()) throw error;
                trace.add("GATT 第 " + attempt + " 次连接失败 " + error);
                if (attempt == maxAttempts || tx != null
                        || (failure != null && failure.startsWith("未识别"))
                        || (attempt > 1 && connectionStatus != CONNECTION_ESTABLISHMENT_FAILED)) {
                    throw error;
                }
                if (gatt != null) gatt.close();
                gatt = null;
                failure = null;
                connectionStatus = BluetoothGatt.GATT_SUCCESS;
                int delay = CONNECT_RETRY_DELAYS_MS[attempt - 1];
                trace.add("GATT 将在 " + delay + " ms 后重试");
                long deadline = SystemClock.elapsedRealtime() + delay;
                long remaining = delay;
                while (!closed && remaining > 0) {
                    wait(remaining);
                    remaining = deadline - SystemClock.elapsedRealtime();
                }
            }
        }
    }

    private void connectOnce(Context context, BluetoothDevice device) throws IOException {
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) throw new IOException("无法启动 BLE 连接");
        awaitReady(15000);
    }

    private void fail(String message) {
        failure = message;
        notifyAll();
    }

    private void awaitReady(int timeout) throws IOException {
        long end = SystemClock.elapsedRealtime() + timeout;
        while (failure == null && (tx == null || pending || subscription != null)) {
            long remaining = end - SystemClock.elapsedRealtime();
            if (remaining <= 0) throw new IOException("等待 BLE 回调超时");
            try { wait(remaining); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException(e); }
        }
        if (failure != null) throw new IOException(failure);
    }

    @Override public synchronized void write(byte[] bytes) throws IOException {
        if (failure != null) throw new IOException(failure);
        pending = true;
        tx.setValue(bytes);
        if (!gatt.writeCharacteristic(tx)) throw new IOException("系统未接受 BLE 写入");
        awaitReady(1500);
    }

    @Override public void write(int value) throws IOException { write(new byte[]{(byte)value}); }

    @Override public synchronized void close() {
        closed = true;
        fail("BLE 连接已关闭");
        if (gatt != null) {
            gatt.close();
            gatt = null;
        }
    }
}
