package app.cubeshuttle.remote;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.ClipData;
import android.content.res.ColorStateList;
import android.content.ClipboardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.PopupWindow;
import android.widget.SeekBar;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.text.TextWatcher;
import android.text.Editable;
import android.text.TextUtils;
import android.widget.Toast;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class MainActivity extends Activity implements BluetoothLink.Listener {
    private static final int DARK = 0xff202336;
    private static final int PAGE = 0xfffdfdfd;
    private static final int SURFACE = 0xfff4f6fb;
    private static final int BLUE = 0xff455a9c;
    private static final int PALE = 0xffe0e4f7;
    private static final int GREY = 0xffe4e3ec;
    private static final int GREEN = 0xff17673d;
    private static final int RED = 0xffa52d35;
    private static final int EXPORT_DRIVE_LOG = 100;
    private final DriveLog driveLog = new DriveLog();
    private BluetoothAdapter adapter;
    private BluetoothLink link;
    private TextView status;
    private CarTelemetryView car;
    private TextView telemetryStatus, joystickHint;
    private final Runnable telemetryTimeout = this::handleTelemetryTimeout;
    private ImageButton connect, brake, left, right, limit, fixed;
    private boolean telemetryAvailable;
    private DriveCommand.SpeedMode speedMode = DriveCommand.SpeedMode.NORMAL;
    private int fixedPercent = 20;
    private int limitPercent = 50;
    private int rotationPercent = 40;
    private SpeedSlider speedSlider;
    private long feedbackFaults;
    private Joystick joystick;
    private View activeControl;
    private int rotationFinger = -1;
    private boolean connected;
    private boolean locked = true;
    private boolean foreground;
    private String deviceName = "";
    private String frame = "S";
    private final BluetoothTrace trace = new BluetoothTrace();
    private AlertDialog scanDialog;
    private BluetoothDevice tracedDevice;
    private final BroadcastReceiver pairingEvents = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (device == null || !device.equals(tracedDevice)) return;
            if (BluetoothDevice.ACTION_PAIRING_REQUEST.equals(intent.getAction())) {
                trace.add("安卓请求配对，variant=" +
                        intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1));
            } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(intent.getAction())) {
                trace.add("安卓配对状态 " +
                        intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, -1) + " → " +
                        intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1));
            }
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
        IntentFilter events = new IntentFilter(BluetoothDevice.ACTION_PAIRING_REQUEST);
        events.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pairingEvents, events, Context.RECEIVER_EXPORTED);
        else registerReceiver(pairingEvents, events);
        buildScreen();
    }

    private void buildScreen() {
        getWindow().setStatusBarColor(PAGE);
        getWindow().setNavigationBarColor(PAGE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setMotionEventSplittingEnabled(true);
        page.setPadding(dp(16), dp(10), dp(16), dp(8));
        page.setBackgroundColor(PAGE);
        setContentView(page);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        connect = iconButton();
        connect.setOnClickListener(view -> {
            if (link == null) chooseDevice();
            else {
                lockBrake();
                disconnect("已断开");
            }
        });
        addControl(controls, connect, 1.25f, 0);

        brake = iconButton();
        brake.setOnClickListener(view -> {
            if (!connected || !foreground) return;
            if (locked) {
                locked = false;
                link.unlock();
                frame = "S";
                updateControls();
            } else {
                lockBrake();
            }
        });
        addControl(controls, brake, 1f, 8);

        Button more = button("⋮", 26);
        more.setContentDescription("更多日志");
        styleButton(more, SURFACE, DARK);
        more.setOnClickListener(view -> showLogs(view));
        LinearLayout.LayoutParams menuSlot = new LinearLayout.LayoutParams(dp(48), dp(48));
        menuSlot.leftMargin = dp(8);
        controls.addView(more, menuSlot);
        add(page, controls, 0, 48);

        status = label("", 13, false);
        status.setMinHeight(dp(22));
        status.setMaxLines(3);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setOnClickListener(view -> {
            if (status.getText().length() == 0 || connected) return;
            new AlertDialog.Builder(this, R.style.CarDialog).setTitle("蓝牙连接状态")
                    .setMessage(status.getText()).setPositiveButton("关闭", null).show();
        });
        LinearLayout.LayoutParams statusSlot = new LinearLayout.LayoutParams(-1, -2);
        statusSlot.topMargin = dp(4);
        statusSlot.bottomMargin = dp(4);
        page.addView(status, statusSlot);
        car = new CarTelemetryView(this);
        car.setBackground(pill(SURFACE, 28));
        car.setOnClickListener(view -> {
            if (hasSpeedSetting() && activeControl == null) showSpeedDialog(false);
        });
        page.addView(car, new LinearLayout.LayoutParams(-1, 0, 0.9f));
        telemetryStatus = label("等待连接", 12, false);
        telemetryStatus.setGravity(Gravity.CENTER);
        telemetryStatus.setMinHeight(dp(24));
        telemetryStatus.setVisibility(View.GONE);

        LinearLayout turns = new LinearLayout(this);
        left = iconButton();
        right = iconButton();
        showIcon(left, ControlIcon.Kind.TURN_LEFT, BLUE, "按住原地逆时针左旋", 40);
        showIcon(right, ControlIcon.Kind.TURN_RIGHT, BLUE, "按住原地顺时针右旋", 40);
        left.setOnTouchListener((view, event) -> hold(view, event, "Q"));
        right.setOnTouchListener((view, event) -> hold(view, event, "E"));
        limit = iconButton();
        fixed = iconButton();
        limit.setOnClickListener(view -> selectSpeedMode(DriveCommand.SpeedMode.LIMITED));
        fixed.setOnClickListener(view -> selectSpeedMode(DriveCommand.SpeedMode.FIXED));
        addControl(turns, left, 1f, 0);
        addControl(turns, limit, 0.9f, 8);
        addControl(turns, fixed, 0.9f, 8);
        addControl(turns, right, 1f, 8);
        add(page, turns, 6, 48);

        LinearLayout driving = new LinearLayout(this);
        driving.setGravity(Gravity.CENTER_VERTICAL);
        driving.setMotionEventSplittingEnabled(true);
        speedSlider = new SpeedSlider(this, this::setSpeedSetting);
        LinearLayout.LayoutParams speedSlot = new LinearLayout.LayoutParams(dp(68), -1);
        speedSlot.rightMargin = dp(12);
        driving.addView(speedSlider, speedSlot);
        joystick = new Joystick();
        driving.addView(joystick, new LinearLayout.LayoutParams(0, -1, 1f));
        page.addView(driving, new LinearLayout.LayoutParams(-1, 0, 1.1f));
        joystickHint = label("", 13, false);
        joystickHint.setGravity(Gravity.CENTER);
        joystickHint.setMinHeight(dp(25));
        joystickHint.setVisibility(View.GONE);
        updateControls();
    }

    private void showLogs(View anchor) {
        if (isMotionCommand(frame)) lockBrake();
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(8), dp(8), dp(8), dp(8));
        PopupWindow menu = new PopupWindow(list, dp(236), -2, true);
        menu.setBackgroundDrawable(pill(SURFACE, 24));
        menu.setElevation(dp(8));
        menu.setOutsideTouchable(true);
        addMenuRow(list, menu, "导出行驶日志", R.drawable.menu_log, this::exportDriveLog);
        addMenuRow(list, menu, "清除当前行驶日志", R.drawable.menu_clear, this::confirmClearDriveLog);
        addMenuRow(list, menu, "查看蓝牙连接日志", R.drawable.menu_bluetooth, this::showBluetoothTrace);
        addMenuRow(list, menu, "调节旋转速度", R.drawable.menu_speed, () -> showSpeedDialog(true));
        addMenuRow(list, menu, "帮助", R.drawable.menu_help, this::showHelp);
        addMenuRow(list, menu, "关于", R.drawable.menu_info, this::showAbout);
        menu.showAsDropDown(anchor, 0, dp(6), Gravity.END);
    }

    private void addMenuRow(LinearLayout list, PopupWindow menu, String title, int icon, Runnable action) {
        TextView row = label(title, 16, false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinHeight(dp(52));
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setCompoundDrawablePadding(dp(14));
        android.graphics.drawable.Drawable graphic = getDrawable(icon);
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(graphic, null, null, null);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x20455a9c), pill(SURFACE, 16), null));
        row.setOnClickListener(view -> {
            menu.dismiss();
            if (isMotionCommand(frame)) lockBrake();
            action.run();
        });
        list.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showHelp() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(22), dp(6), dp(22), dp(10));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);

        addHelpRow(list, ControlIcon.Kind.BLUETOOTH, GREEN, "蓝牙", "点按连接或断开。绿色表示已连接。");
        addHelpRow(list, ControlIcon.Kind.PARK, RED, "驻车", "点按驻车或解除驻车。红色表示驻车。");
        addHelpRow(list, ControlIcon.Kind.JOYSTICK, BLUE, "摇杆", "点按或拖动选方向。普通和限速模式松手停车。定速模式松手保持，点中心停车。");
        addHelpRow(list, ControlIcon.Kind.LIMIT_SPEED, GREEN, "限速", "点按开启。下方百分比是设定的速度上限。");
        addHelpRow(list, ControlIcon.Kind.FIXED_SPEED, GREEN, "定速", "点按开启。下方百分比是设定的行驶速度。");
        addHelpRow(list, ControlIcon.Kind.SPEED_SETTING, BLUE, "设定速度", "开启限速或定速后，用左侧滑块或点击车身设置百分比。");
        addHelpRow(list, ControlIcon.Kind.TURN_LEFT, BLUE, "左转", "按住原地左转，松手停止。旋转速度在菜单设置。");
        addHelpRow(list, ControlIcon.Kind.TURN_RIGHT, BLUE, "右转", "按住原地右转，松手停止。旋转速度在菜单设置。");
        addHelpRow(list, ControlIcon.Kind.IMU, GREEN, "IMU 正常", "标定完成，控制器收到有效且未过期的航向，可用于纠偏。");
        addHelpRow(list, ControlIcon.Kind.IMU_WARNING, 0xffb67500, "IMU 不可用", "正在标定、航向失效或数据未更新。上电后请在水平地面静置至绿色。");
        addHelpRow(list, ControlIcon.Kind.HEADING, GREEN, "航向纠偏", "航向保持正在工作时显示。");
        addHelpRow(list, ControlIcon.Kind.LATERAL, GREEN, "横移纠偏", "横移纠偏正在工作时显示。");
        addHelpRow(list, ControlIcon.Kind.RPM, BLUE, "实测轮速", "四角是各轮 RPM。上箭头为向前，下箭头为向后。长横线表示暂无数据。");
        addHelpRow(list, ControlIcon.Kind.WHEEL_WARNING, RED, "轮速故障", "红色感叹号标在反馈异常轮胎的内侧，靠近车身。");

        new AlertDialog.Builder(this, R.style.CarDialog).setTitle("帮助")
                .setView(scroll).setPositiveButton("关闭", null).show();
    }

    private void addHelpRow(LinearLayout list, ControlIcon.Kind kind, int color,
                            String meaning, String description) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(7), 0, dp(7));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(new ControlIcon(kind, color, dp(24)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconSlot = new LinearLayout.LayoutParams(dp(24), dp(24));
        iconSlot.rightMargin = dp(12);
        row.addView(icon, iconSlot);
        TextView explanation = label(meaning + "：" + description, 14, false);
        row.addView(explanation, new LinearLayout.LayoutParams(0, -2, 1));
        list.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showAbout() {
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
            // 版本号无法读取时仍显示应用用途。
        }
        new AlertDialog.Builder(this, R.style.CarDialog).setTitle("关于")
                .setMessage("Car Remote  " + version + "\n\nSTM32 麦轮小车蓝牙遥控器")
                .setPositiveButton("关闭", null).show();
    }

    private boolean hasSpeedSetting() {
        return speedMode != DriveCommand.SpeedMode.NORMAL;
    }

    private int speedSetting() {
        return speedMode == DriveCommand.SpeedMode.FIXED ? fixedPercent : limitPercent;
    }

    private static boolean isMotionCommand(String command) {
        return !command.equals("S") && !command.equals("B");
    }

    private void selectSpeedMode(DriveCommand.SpeedMode requested) {
        if (!foreground || activeControl != null) return;
        if (isMotionCommand(frame)) sendDrive("S");
        joystick.center();
        speedMode = speedMode == requested ? DriveCommand.SpeedMode.NORMAL : requested;
        speedSlider.setPercent(speedSetting());
        updateControls();
    }

    private void setSpeedSetting(int percent) {
        if (speedMode == DriveCommand.SpeedMode.FIXED) fixedPercent = percent;
        else if (speedMode == DriveCommand.SpeedMode.LIMITED) limitPercent = percent;
        else return;
        speedSlider.setPercent(percent);
        joystick.refreshSpeedSetting();
        updateSpeedControls();
    }

    private void showSpeedDialog(boolean rotation) {
        if (isMotionCommand(frame)) lockBrake();
        int initial = rotation ? rotationPercent : speedSetting();
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(8), dp(24), 0);
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setText(Integer.toString(initial));
        input.setSelectAllOnFocus(true);
        content.addView(input, new LinearLayout.LayoutParams(-1, -2));

        if (rotation) {
            SeekBar slider = new SeekBar(this);
            slider.setMax(99);
            slider.setProgress(initial - 1);
            slider.setContentDescription("旋转速度百分比");
            content.addView(slider, new LinearLayout.LayoutParams(-1, -2));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar view, int value, boolean fromUser) {
                    if (fromUser) input.setText(Integer.toString(value + 1));
                }
                @Override public void onStartTrackingTouch(SeekBar view) {}
                @Override public void onStopTrackingTouch(SeekBar view) {}
            });
            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                    int speed = readPercent(value);
                    if (speed > 0) slider.setProgress(speed - 1);
                }
                @Override public void afterTextChanged(Editable value) {}
            });
        }

        AlertDialog dialog = new AlertDialog.Builder(this, R.style.CarDialog)
                .setTitle(rotation ? "调节旋转速度" : speedMode == DriveCommand.SpeedMode.FIXED ? "设置定速" : "设置限速")
                .setMessage(rotation ? "输入 1–100%，也可拖动滑块。" : "输入 1–100% 的平移速度。")
                .setView(content).setNegativeButton("取消", null)
                .setPositiveButton("确定", null).create();
        dialog.setOnShowListener(window -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    int value = readPercent(input.getText());
                    if (value == 0) {
                        input.setError("请输入 1 到 100");
                        return;
                    }
                    if (rotation) rotationPercent = value;
                    else setSpeedSetting(value);
                    dialog.dismiss();
                }));
        dialog.show();
    }

    private static int readPercent(CharSequence text) {
        try {
            int value = Integer.parseInt(text.toString().trim());
            return value >= 1 && value <= 100 ? value : 0;
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    private ImageButton iconButton() {
        ImageButton button = new ImageButton(this);
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        button.setPadding(0, 0, 0, 0);
        button.setStateListAnimator(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x21455a9c),
                null, pill(0xffffffff, 24)));
        return button;
    }

    private void showIcon(ImageButton button, ControlIcon.Kind kind, int color, String description, int size) {
        if (!Integer.valueOf(color).equals(button.getTag())) {
            button.setImageDrawable(new ControlIcon(kind, color, dp(size)));
            button.setTag(color);
        }
        button.setContentDescription(description);
    }

    private void handleTelemetryTimeout() {
        telemetryAvailable = false;
        car.clearSpeeds();
        telemetryStatus.setText("轮速回传中断");
        if (isMotionCommand(frame)) lockBrake();
        else updateControls();
    }

    private void chooseDevice() {
        if (adapter == null || !getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            status.setText("手机不支持低功耗蓝牙");
            return;
        }
        if (Build.VERSION.SDK_INT >= 31 &&
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1);
            return;
        }
        try {
            if (!adapter.isEnabled()) {
                new AlertDialog.Builder(this, R.style.CarDialog).setMessage("请先打开蓝牙。")
                        .setPositiveButton("蓝牙设置", (dialog, item) -> openBluetoothSettings()).show();
                return;
            }
            List<BluetoothDevice> devices = new ArrayList<>();
            for (BluetoothDevice device : adapter.getBondedDevices()) {
                if (device.getType() != BluetoothDevice.DEVICE_TYPE_CLASSIC) devices.add(device);
            }
            String[] names = new String[devices.size() + 1];
            names[0] = "扫描附近 BLE 设备";
            for (int i = 0; i < devices.size(); ++i) {
                BluetoothDevice device = devices.get(i);
                String name = device.getName();
                names[i + 1] = (name == null ? "蓝牙设备" : name) + "  ·  " + device.getAddress();
            }
            new AlertDialog.Builder(this, R.style.CarDialog).setTitle("选择小车的蓝牙")
                    .setItems(names, (dialog, item) -> {
                        if (item == 0) scanBle();
                        else connectTo(devices.get(item - 1));
                    }).show();
        } catch (SecurityException error) {
            status.setText("请允许附近设备权限");
        }
    }

    private void openBluetoothSettings() {
        startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
    }

    private void scanBle() {
        String permission = Build.VERSION.SDK_INT >= 31
                ? Manifest.permission.BLUETOOTH_SCAN : Manifest.permission.ACCESS_FINE_LOCATION;
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{permission}, 2);
            return;
        }
        BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            status.setText("BLE 扫描不可用，请检查蓝牙开关");
            return;
        }
        List<BluetoothDevice> found = new ArrayList<>();
        Set<String> addresses = new HashSet<>();
        ArrayAdapter<String> names = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        AlertDialog dialog = new AlertDialog.Builder(this, R.style.CarDialog).setTitle("正在扫描附近 BLE 设备")
                .setAdapter(names, null).setNegativeButton("取消", null).create();
        ScanCallback callback = new ScanCallback() {
            @Override public void onScanResult(int callbackType, ScanResult result) {
                if (scanDialog != dialog) return;
                BluetoothDevice device = result.getDevice();
                String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
                if (name == null) name = device.getName();
                if (name == null || !addresses.add(device.getAddress())) return;
                found.add(device);
                names.add(name + "  ·  " + device.getAddress());
            }

            @Override public void onScanFailed(int errorCode) {
                trace.add("BLE 扫描失败 code=" + errorCode);
                if (scanDialog == dialog) dialog.setTitle("BLE 扫描失败 · " + errorCode);
            }
        };
        scanDialog = dialog;
        Runnable finishScan = () -> {
            if (scanDialog != dialog) return;
            scanner.stopScan(callback);
            trace.add("BLE 扫描结束，找到 " + found.size() + " 个有名称的设备");
            dialog.setTitle(found.isEmpty() ? "未找到有名称的 BLE 设备" : "选择小车的 BLE 设备");
        };
        dialog.setOnDismissListener(window -> {
            status.removeCallbacks(finishScan);
            scanner.stopScan(callback);
            if (scanDialog == dialog) scanDialog = null;
        });
        dialog.show();
        dialog.getListView().setOnItemClickListener((list, row, index, id) -> {
            scanner.stopScan(callback);
            dialog.dismiss();
            connectTo(found.get(index));
        });
        trace.add("开始扫描附近 BLE 设备");
        scanner.startScan(callback);
        status.postDelayed(finishScan, 8000);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            if (requestCode == 1) chooseDevice();
            else if (requestCode == 2) scanBle();
        }
    }

    private void connectTo(BluetoothDevice device) {
        try {
            deviceName = device.getName();
            if (deviceName == null) deviceName = "蓝牙设备";
            tracedDevice = device;
            link = new BluetoothLink(this, device, this, trace);
            updateControls();
            status.setText("正在连接 " + deviceName + "…");
            link.start();
        } catch (SecurityException error) {
            disconnect("请允许 Car Remote 使用附近设备");
        }
    }

    private void showBluetoothTrace() {
        String report = trace.report();
        new AlertDialog.Builder(this, R.style.CarDialog).setTitle("蓝牙连接日志")
                .setMessage(report)
                .setPositiveButton("复制", (dialog, item) -> {
                    ClipboardManager clipboard = getSystemService(ClipboardManager.class);
                    if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("蓝牙诊断", report));
                })
                .setNegativeButton("关闭", null).show();
    }

    @Override public void telemetry(BluetoothLink current, String report) {
        long wallMs = System.currentTimeMillis();
        long monotonicMs = SystemClock.elapsedRealtime();
        String lastSent = current.lastSentCommand();
        WheelTelemetry sample = WheelTelemetry.parse(report);
        if (sample == null) return;
        int[] speeds = sample.speeds;
        long faults = sample.faults;
        runOnUiThread(() -> {
            if (link != current) return;
            driveLog.append(wallMs, monotonicMs, lastSent, sample);
            boolean firstReport = !telemetryAvailable;
            telemetryAvailable = true;

            boolean newFault = faults != feedbackFaults;
            feedbackFaults = faults;
            car.setSpeeds(speeds);
            car.setSensorStatus(sample);
            telemetryStatus.setText(faults == 0 ? "实测轮速 · ↑ 向前 / ↓ 向后" : "编码器反馈故障 · " + faults);
            car.removeCallbacks(telemetryTimeout);
            car.postDelayed(telemetryTimeout, 1500);
            if (newFault && faults > 0 && !locked) lockBrake();
            else if (firstReport) updateControls();
            else updateSpeedControls();
        });
    }

    private void confirmClearDriveLog() {
        if (driveLog.isEmpty()) {
            Toast.makeText(this, "当前没有行驶日志", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this, R.style.CarDialog)
                .setTitle("清除当前行驶日志？")
                .setMessage("清除后，下一条轮速回传会从 0 毫秒开始记录。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清除", (dialog, item) -> {
                    driveLog.clear();
                    Toast.makeText(this, "已清除当前行驶日志", Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void exportDriveLog() {
        if (driveLog.isEmpty()) {
            Toast.makeText(this, "还没有收到轮速数据", Toast.LENGTH_SHORT).show();
            return;
        }
        lockBrake();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/csv")
                .putExtra(Intent.EXTRA_TITLE, "car-drive-" + stamp + ".csv");
        startActivityForResult(save, EXPORT_DRIVE_LOG);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != EXPORT_DRIVE_LOG || resultCode != RESULT_OK ||
                data == null || data.getData() == null) return;
        byte[] csv = driveLog.csv().getBytes(StandardCharsets.UTF_8);
        new Thread(() -> {
            String message = "行驶日志已保存";
            try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                if (out == null) throw new IOException("无法打开导出文件");
                out.write(csv);
            } catch (IOException | SecurityException error) {
                message = "保存行驶日志失败";
            }
            final String result = message;
            runOnUiThread(() -> Toast.makeText(this, result, Toast.LENGTH_SHORT).show());
        }, "CarRemote-CsvExport").start();
    }

    @Override public void connected(BluetoothLink current) {
        runOnUiThread(() -> {
            if (link != current) return;
            connected = true;
            if (!telemetryAvailable) {
                telemetryStatus.setText("等待轮速回传");
                car.postDelayed(telemetryTimeout, 2500);
            }
            lockBrake();
        });
    }

    @Override public void failed(BluetoothLink current, String reason) {
        runOnUiThread(() -> {
            if (link == current) disconnect(deviceName + " · " + reason);
        });
    }

    private void disconnect(String message) {
        car.removeCallbacks(telemetryTimeout);
        car.clearSpeeds();
        telemetryAvailable = false;
        telemetryStatus.setText("等待连接");
        BluetoothLink old = link;
        if (old != null) old.close();
        link = null;
        connected = false;
        lockBrake();
        status.setText(message.equals("已断开") ? "" : message);
    }

    private void lockBrake() {
        locked = true;
        activeControl = null;
        rotationFinger = -1;
        if (link != null) link.brake();
        joystick.center();
        frame = "B";
        updateControls();
    }

    private void updateControls() {
        boolean enabled = connected && foreground && !locked;
        joystick.setEnabled(enabled);
        left.setEnabled(enabled);
        right.setEnabled(enabled);
        brake.setEnabled(connected && foreground);
        String bluetoothLabel = connected ? "已连接，点按断开" : link == null ? "已断开，点按连接" : "连接中，点按取消";
        showIcon(connect, ControlIcon.Kind.BLUETOOTH, connected ? GREEN : 0xff686e7c, "蓝牙" + bluetoothLabel, 40);
        showIcon(brake, ControlIcon.Kind.PARK, locked ? RED : 0xff686e7c,
                locked ? "已驻车，点按解除驻车" : "点按驻车", 40);
        if (connected) status.setText(deviceName);
        switch (speedMode) {
            case FIXED: joystickHint.setText("左侧设定速度 · 点中心停车"); break;
            case LIMITED: joystickHint.setText("左侧设定限速 · 松手停车"); break;
            default: joystickHint.setText("推远加速 · 松手停车"); break;
        }
        updateSpeedControls();
    }

    private void updateSpeedControls() {
        boolean limiting = speedMode == DriveCommand.SpeedMode.LIMITED;
        boolean holding = speedMode == DriveCommand.SpeedMode.FIXED;
        showIcon(limit, ControlIcon.Kind.LIMIT_SPEED, limiting ? GREEN : 0xff636a78,
                limiting ? "关闭限速" : "开启限速", 38);
        showIcon(fixed, ControlIcon.Kind.FIXED_SPEED, holding ? GREEN : 0xff636a78,
                holding ? "关闭定速" : "开启定速", 38);
        limit.setSelected(limiting);
        fixed.setSelected(holding);
        limit.setEnabled(foreground && activeControl == null);
        fixed.setEnabled(foreground && activeControl == null);
        speedSlider.setVisibility(hasSpeedSetting() ? View.VISIBLE : View.GONE);
        car.setClickable(hasSpeedSetting());
        char direction = isMotionCommand(frame) ? frame.charAt(0) : 'S';
        boolean rotating = direction == 'Q' || direction == 'E';
        int percent = rotating ? rotationPercent
                : direction != 'S' && frame.length() == 4 ? readPercent(frame.substring(1)) : 0;
        car.setDashboard(connected, locked, speedMode, direction, percent, speedSetting());
    }

    private void sendDrive(String next) {
        if (!connected || locked || !foreground) return;
        frame = next;
        link.drive(DriveCommand.toWireCommand(next));
        updateSpeedControls();
    }

    private boolean claim(View view) {
        if (!connected || locked || !foreground || activeControl != null) return false;
        activeControl = view;
        updateSpeedControls();
        return true;
    }

    private void release(View view) {
        if (activeControl != view) return;
        activeControl = null;
        sendDrive("S");
    }

    private boolean hold(View view, MotionEvent event, String motion) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (claim(view)) {
                    joystick.center();
                    rotationFinger = event.getPointerId(0);
                    view.setPressed(true);
                    sendDrive(String.format(Locale.ROOT, "%s%03d", motion, rotationPercent));
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(event.getActionIndex()) != rotationFinger) break;
                // The finger holding the rotation button has lifted.
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                view.setPressed(false);
                if (activeControl == view) {
                    rotationFinger = -1;
                    release(view);
                }
                break;
            default:
                break;
        }
        return true;
    }

    @Override public void onBackPressed() {
        if (isMotionCommand(frame)) lockBrake();
        new AlertDialog.Builder(this, R.style.CarDialog).setTitle("退出遥控器？")
                .setMessage("退出时会发送停车指令并断开蓝牙。")
                .setNegativeButton("取消", null)
                .setPositiveButton("退出", (dialog, button) -> {
                    lockBrake();
                    finish();
                }).show();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        updateControls();
    }

    @Override protected void onPause() {
        foreground = false;
        if (scanDialog != null) scanDialog.dismiss();
        lockBrake();
        super.onPause();
    }

    @Override protected void onDestroy() {
        car.removeCallbacks(telemetryTimeout);
        unregisterReceiver(pairingEvents);
        if (link != null) link.close();
        link = null;
        super.onDestroy();
    }

    private int dp(float value) { return Math.round(getResources().getDisplayMetrics().density * value); }

    private TextView label(String content, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(content);
        view.setTextSize(size);
        view.setTextColor(DARK);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private Button button(String text, int size) {
        Button view = new Button(this);
        view.setText(text);
        view.setTextSize(size);
        view.setAllCaps(false);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(4), 0, dp(4), 0);
        view.setMinWidth(0);
        view.setMinimumWidth(0);
        view.setSingleLine(true);
        if (Build.VERSION.SDK_INT >= 26) {
            view.setAutoSizeTextTypeUniformWithConfiguration(11, size, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
        } else {
            view.setEllipsize(TextUtils.TruncateAt.END);
        }
        view.setStateListAnimator(null);
        return view;
    }

    private GradientDrawable pill(int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    private void styleButton(Button view, int color, int textColor) {
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28000000),
                pill(color, 28), null));
        view.setTextColor(textColor);
    }

    private void addControl(LinearLayout row, View button, float weight, int gap) {
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, dp(48), weight);
        slot.leftMargin = dp(gap);
        row.addView(button, slot);
    }

    private void add(LinearLayout parent, View view, int top, int height) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, dp(height));
        layout.topMargin = dp(top);
        parent.addView(view, layout);
    }

    private final class Joystick extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final DriveCommand driveCommand = new DriveCommand();
        private float targetX, targetY, shownX, shownY;
        private float stickX, stickY;
        private long lastFrameMs;
        private char previousDirection = 'S';
        private int finger = -1;

        Joystick() {
            super(MainActivity.this);
            setContentDescription("车身平移摇杆");
        }

        private float radius() {
            return Math.max(1f, Math.min(Math.min(getWidth(), getHeight()) / 2f - dp(5), dp(hasSpeedSetting() ? 116 : 150)));
        }

        private float travel() {
            return radius() * 0.62f;
        }

        void center() {
            targetX = targetY = stickX = stickY = 0;
            previousDirection = 'S';
            driveCommand.reset();
            finger = -1;
            left.setPressed(false);
            right.setPressed(false);
            invalidate();
        }

        // 只给摇杆图形加阻尼，控制指令和松手停车仍立即处理。
        private void updateKnobPosition() {
            long now = SystemClock.uptimeMillis();
            float elapsedMs = Math.min(32, Math.max(1, now - lastFrameMs));
            lastFrameMs = now;
            float responseMs = targetX == 0 && targetY == 0 ? 23f : 36f;
            float weight = 1f - (float) Math.exp(-elapsedMs / responseMs);
            shownX += (targetX - shownX) * weight;
            shownY += (targetY - shownY) * weight;
            if (Math.hypot(targetX - shownX, targetY - shownY) > 0.35f) {
                postInvalidateOnAnimation();
            } else {
                shownX = targetX;
                shownY = targetY;
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, radius = radius();
            if (radius < dp(25)) return;
            updateKnobPosition();
            paint.setColor(SURFACE);
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setColor(PALE);
            canvas.drawCircle(cx, cy, radius * 0.94f, paint);
            paint.setColor(0xffc9d0eb);
            paint.setStrokeWidth(dp(1));
            canvas.drawLine(cx - radius * .55f, cy, cx + radius * .55f, cy, paint);
            canvas.drawLine(cx, cy - radius * .55f, cx, cy + radius * .55f, paint);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(dp(14));
            paint.setColor(DARK);
            canvas.drawText("↑", cx, cy - radius * .75f, paint);
            canvas.drawText("↓", cx, cy + radius * .86f, paint);
            canvas.drawText("←", cx - radius * .82f, cy + dp(5), paint);
            canvas.drawText("→", cx + radius * .82f, cy + dp(5), paint);
            float knobRadius = Math.min(dp(26), radius * .23f);
            paint.setColor(0x32455a9c);
            canvas.drawCircle(cx + shownX, cy + shownY + dp(3), knobRadius, paint);
            paint.setColor(isEnabled() ? (hasSpeedSetting() ? GREEN : BLUE) : 0xff8992ad);
            canvas.drawCircle(cx + shownX, cy + shownY, knobRadius, paint);
            paint.setColor(0x55ffffff);
            canvas.drawCircle(cx + shownX, cy + shownY, knobRadius * .29f, paint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!isEnabled()) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    double distance = Math.hypot(event.getX() - getWidth() / 2f,
                            event.getY() - getHeight() / 2f);
                    if (distance > radius() || !claim(this)) return false;
                    finger = event.getPointerId(0);
                    driveCommand.reset();
                    drag(event.getX(), event.getY());
                    shownX = targetX;
                    shownY = targetY;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int index = event.findPointerIndex(finger);
                    if (activeControl == this && index >= 0) drag(event.getX(index), event.getY(index));
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                    if (finger != event.getPointerId(event.getActionIndex())) return true;
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    break;
                default:
                    return true;
            }
            if (activeControl != this) return true;
            if (DriveCommand.holdsAfterRelease(speedMode, event.getActionMasked() == MotionEvent.ACTION_CANCEL)) {
                int index = event.getActionIndex();
                drag(event.getX(index), event.getY(index));
                finger = -1;
                activeControl = null;
                updateSpeedControls();
                return true;
            }
            center();
            release(this);
            return true;
        }

        void refreshSpeedSetting() {
            boolean holdingFixedPosition = speedMode == DriveCommand.SpeedMode.FIXED
                    && activeControl == null && frame.length() == 4 && isMotionCommand(frame);
            if (activeControl == this || holdingFixedPosition) sendStickCommand();
        }

        private void drag(float touchX, float touchY) {
            float travel = travel();
            stickX = (touchX - getWidth() / 2f) / travel;
            stickY = (touchY - getHeight() / 2f) / travel;
            sendStickCommand();
        }

        private void sendStickCommand() {
            float travel = travel();
            float dx = stickX;
            float dy = stickY;
            String command = driveCommand.translation(dx, dy, speedMode, speedSetting());
            char direction = command.charAt(0);
            // 摇杆图形跟随手指，进入死区就回中；方向和速度仍由指令逻辑决定。
            float position = Math.max(1f, (float) Math.hypot(dx, dy));
            targetX = direction == 'S' ? 0 : dx * travel / position;
            targetY = direction == 'S' ? 0 : dy * travel / position;
            if (speedMode == DriveCommand.SpeedMode.FIXED && direction == 'S') {
                shownX = shownY = 0;
            }
            if (direction != previousDirection) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                previousDirection = direction;
            }
            sendDrive(command);
            invalidate();
        }
    }
}
