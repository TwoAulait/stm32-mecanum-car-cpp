package app.cubeshuttle.remote;

import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.os.SystemClock;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class BluetoothLink {
    interface Listener {
        void connected(BluetoothLink link);
        void failed(BluetoothLink link, String reason);
        void telemetry(BluetoothLink link, String report);
    }

    private final Context context;
    private final BleSerial ble;
    private final BluetoothDevice device;
    private final Listener listener;
    private final BluetoothTrace trace;
    private volatile boolean closed;
    private volatile String lastSent = "";
    private String command = "B";
    private boolean unlockPending;

    BluetoothLink(Context context, BluetoothDevice device, Listener listener, BluetoothTrace trace) {
        this.context = context.getApplicationContext();
        this.trace = trace;
        ble = new BleSerial(trace, report -> listener.telemetry(this, report));
        this.device = device;
        this.listener = listener;
    }

    void start() {
        new Thread(this::run, "CubeShuttle-BLE").start();
    }

    synchronized void drive(String next) {
        if (!command.equals("B")) {
            command = next;
            if (next.equals("S")) notifyAll();
        }
    }

    synchronized void brake() {
        unlockPending = false;
        command = "B";
        notifyAll();
    }

    synchronized void unlock() {
        unlockPending = true;
        command = "S";
        notifyAll();
    }

    void close() {
        synchronized (this) {
            closed = true;
            notifyAll();
        }
        ble.close();
    }

    private void run() {
        String stage = "BLE 串口连接";
        try {
            trace.add("BLE 开始，type=" + device.getType()
                    + " bond=" + device.getBondState() + " 缓存 UUID=" + Arrays.toString(device.getUuids()));
            ble.open(context, device);
            stage = "发送初始刹车指令";
            send("B");
            if (closed) return;
            trace.add("首次刹车指令写入完成");
            listener.connected(this);
            stage = "发送控制指令";
            String previous = "B";
            long sentAt = SystemClock.elapsedRealtime();
            while (!closed) {
                String frame;
                synchronized (this) {
                    long remaining = 50 - (SystemClock.elapsedRealtime() - sentAt);
                    while (!closed && !unlockPending && remaining > 0 &&
                            (command.equals(previous) || (!command.equals("B") && !command.equals("S")))) {
                        wait(remaining);
                        remaining = 50 - (SystemClock.elapsedRealtime() - sentAt);
                    }
                    if (closed) break;
                    frame = unlockPending ? "U" : command;
                    unlockPending = false;
                }
                sentAt = SystemClock.elapsedRealtime();
                send(frame);
                previous = frame;
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (SecurityException error) {
            trace.add(stage + " 权限错误 " + error);
            if (!closed) listener.failed(this, "请允许 Car Remote 使用附近设备");
        } catch (IOException error) {
            if (!closed) trace.add(stage + "失败 " + error);
            if (!closed) listener.failed(this, stage + "失败\n" + error);
        } finally {
            close();
        }
    }

    private void send(String frame) throws IOException {
        ble.write((frame + "\n").getBytes(StandardCharsets.US_ASCII));
        lastSent = frame;
    }

    String lastSentCommand() { return lastSent; }
}
