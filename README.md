# STM32 麦克纳姆轮小车

[技术文档](docs/技术文档-更新/技术文档.md) · [UML 类图](docs/技术文档-更新/图片和附件/uml.png) · [函数调用图](docs/技术文档-更新/图片和附件/函数调用关系图.png) · [数据流图](docs/技术文档-更新/图片和附件/数据流图.png) · [固件构建](#编译和调试) · [Android 构建](#构建-android-应用)

STM32F103C8T6 驱动四个麦克纳姆轮。Android 应用通过蓝牙发送平移、旋转和驻车指令，显示四轮实测转速与纠偏状态，并导出行驶日志。

- **车身控制**　平移时保持航向，前进和后退时同时抑制横向偏移。两个控制器分别修正旋转速度和侧向速度。
- **车轮控制**　运动学逆解给出四轮目标转速，每轮独立执行前馈与 PI 调节。航向不可用时保留四轮速度闭环。
- **保护机制**　运动指令超时或串口异常时制动。单轮持续反馈异常时锁定整车驻车。

首次接线请核对技术文档第 2.4 节的引脚、轮序和供电。上电后保持底盘静止，等待 IMU 标定完成。

## Android 应用截图

| 遥控主界面 | 帮助页 |
| :---: | :---: |
| <img src="docs/screenshots/android-dashboard.png" alt="Android 遥控主界面，显示四轮转速、模式按钮和摇杆" width="320"> | <img src="docs/screenshots/android-help.png" alt="Android 帮助页，说明操作和仪表图标" width="320"> |

## 实车演示

[观看麦克纳姆轮小车实车演示（MP4）](docs/videos/mecanum-car-demo.mp4)

## 工程目录与阅读顺序

先读 [main.c](Core/Src/main.c) 里的 `App_Init()` 和 `App_Loop()` 两处调用，再打开 [app_main.cpp](App/app_main.cpp) 的末尾。读懂主循环后，按你关心的问题往下找。

~~~text
stm32-mecanum-car-cpp/
├── Core/                      CubeMX 生成的入口、外设初始化和中断入口
│   ├── Inc/                   C 头文件
│   └── Src/                   C 实现，程序入口在 main.c
├── App/                       手写的 STM32 固件代码
│   ├── app_main.h / .cpp       C 调用 C++ 的入口和主循环调度
│   ├── WheelOrder.h           四轮的统一顺序
│   ├── control/               整车控制、运动学、航向、横移和四轮 PI
│   ├── comm/                  指令拼帧、校验、轮速遥测
│   ├── task/                  遥控状态、刹车指令、失联停车
│   └── hal/                   电机输出、编码器计数、蓝牙串口、MPU6050
├── docs/技术文档-更新/技术文档.md           硬件接线、控制与联调
├── Drivers/                   ST HAL 和 CMSIS
├── android-app/               手机端 Java 源码、资源和构建脚本
├── cmake/                     工具链和 CubeMX 构建配置
├── .vscode/                   编辑器、调试与实时监视配置
└── build/                     本地构建生成，不随源码提交
~~~

**容易混淆的两个目录**　`App/` 编译进 STM32 的 ELF 固件，`android-app/` 单独打包成手机 APK。两端通过蓝牙串口传输文本，代码互相独立。`App/hal/` 是针对这台车编写的器件驱动，芯片的 HAL 库仍在 `Drivers/`。

## 固件如何运行

下面按调用顺序展开。缩进表示调用关系，括号里是实现所在的文件。

~~~text
main()                                           (Core/Src/main.c)
├── HAL、时钟、GPIO、TIM4、USART1、I²C2 初始化
├── App_Init(&htim4, &huart1, &hi2c2)             (app_main.cpp，只执行一次)
│   ├── BluetoothSerial_Start() / MotorOutput_Start()
│   ├── Mpu6050_Start()                          记录 I²C2 句柄并安排首次探测
│   └── chassis.initialize() / driveTask.initialize()
└── while (1) → App_Loop()                     (app_main.cpp，反复执行)
    ├── driveTask.checkTimeout()                 检查指令是否超时
    ├── readCommands()                           每次最多读取 16 个字节
    │   ├── BluetoothSerial_ReadByte()                     从接收队列取一个字节
    │   ├── parser.push(byte, command)          收齐并校验一帧
    │   └── driveTask.accept()                   处理刹车、解锁和运动指令
    │       └── chassis.requestVelocity()        保存前进、横移、左旋的目标速度
    ├── updateHeading()                         推进 I²C，收到新样本才更新估计器
    ├── 距上次控制满 10 ms 时
    │   ├── readEncoders() / headingEstimator.latest() 读取反馈
    │   └── chassis.update()                     协调航向、轮速和保护
    │       ├── headingController                有新鲜航向反馈时计算纠偏
    │       ├── lateralController                前后行驶且航向有效时计算侧向修正
    │       ├── mecanumTargets()                 换算四轮目标并限制轮速
    │       └── wheel.update() × 4               各轮独立测速、计算 PI 和限制输出变化
    ├── applyOutputs() → MotorOutput_Set()        只向硬件写入变化的输出
    └── publishWheelSpeeds() → BluetoothSerial_Send() 满 200 ms 且串口空闲时尝试发送
~~~

**为什么把刹车放在控制周期外？** 主循环一直运行，只有测速和 PI 计算需要等待约 10 ms。收到 `B` 时，`DriveTask::accept()` 调用底盘锁定刹车并清零输出，随后同一轮主循环的 `applyOutputs()` 就能写入硬件。

### 中断怎样把数据交给主循环

| 事件 | 中断中执行的代码 | 主循环怎样使用 |
| --- | --- | --- |
| USART1 收到字节 | `USART1_IRQHandler` → HAL → `HAL_UART_RxCpltCallback`，将字节放入接收队列 | `BluetoothSerial_ReadByte()` 取字节，`CommandParser` 拼帧 |
| 编码器 A 相上升沿 | CubeMX 生成的 EXTI 中断入口 → `HAL_GPIO_EXTI_IRQHandler()` → `HAL_GPIO_EXTI_Callback()`，读取 B 相决定计数加一或减一 | `WheelEncoders_ReadCount()` 读累计值，单轮控制器用两次读数的差计算 RPM |
| USART1 发完一帧 | `HAL_UART_TxCpltCallback()` 清除发送忙标志 | `BluetoothSerial_IsSending()` 判断能否发送下一帧 |

中断入口在 [stm32f1xx_it.c](Core/Src/stm32f1xx_it.c)。串口回调在 [BluetoothSerial.c](App/hal/BluetoothSerial.c)，编码器回调在 [WheelEncoders.c](App/hal/WheelEncoders.c)。查“编码器没有读数”时，先看累计值是否变化，再查转速计算。

## App 目录逐文件说明

头文件 `.h` 和 `.hpp` 主要说明可以调用什么、需要哪些数据，`.c` 和 `.cpp` 展示具体步骤。轮序、指令和航向样本的数据定义可以直接在各自的头文件中查看。

| 文件 | 职责与建议先读的代码 |
| --- | --- |
| [app_main.h](App/app_main.h) · [app_main.cpp](App/app_main.cpp) | 声明 C 可调用的入口。初始化各模块，并安排读指令、取反馈、运行控制和提交输出的顺序。 |
| [MotorOutput.c](App/hal/MotorOutput.c) · [WheelEncoders.c](App/hal/WheelEncoders.c) | 两个模块分别提交方向与 PWM，以及响应编码器中断、提供累计计数。 |
| [BluetoothSerial.c](App/hal/BluetoothSerial.c) | 处理 UART 接收队列、异步发送和串口错误。 |
| [Mpu6050.c](App/hal/Mpu6050.c) | 识别并配置 MPU6050 或 MPU6500，读出三轴加速度和三轴角速度。航向由 `HeadingEstimator` 计算。 |
| [HeadingEstimator.cpp](App/control/HeadingEstimator.cpp) · [HeadingController.cpp](App/control/HeadingController.cpp) | 前者根据角速度估算相对航向，后者根据航向误差计算转向修正。 |
| [Command.hpp](App/comm/Command.hpp) | `Action` 枚举表示动作，`Command` 结构体保存动作和百分比。底盘收到的是已经解析的数据。 |
| [CommandParser.hpp](App/comm/CommandParser.hpp) · [CommandParser.cpp](App/comm/CommandParser.cpp) | 保存尚未收齐的字符。读 `push()` 看收帧过程，读 `decode()` 看允许哪些指令。只有完整、有效的帧才填入指令并返回 true。 |
| [DriveTask.cpp](App/task/DriveTask.cpp) | 把遥控指令换成车身速度，处理刹车、解锁和失联停车。 |
| [WheelTelemetry.cpp](App/comm/WheelTelemetry.cpp) | 打包四轮转速、航向、横移、航向保持状态和故障轮位，交给串口发送 22 字段帧。 |
| [LateralController.cpp](App/control/LateralController.cpp) | 累加四轮脉冲增量，结合航向估算横移，计算纠偏速度。 |
| [MecanumChassis.hpp](App/control/MecanumChassis.hpp) · [MecanumChassis.cpp](App/control/MecanumChassis.cpp) | 一个底盘对象持有四个单轮控制器。读 `requestVelocity()` 看车身目标怎样进入底盘，读 `update()` 看任一轮失速怎样触发全车停车。对外通过 `state()` 提供只读状态。 |
| [MecanumKinematics.hpp](App/control/MecanumKinematics.hpp) · [MecanumKinematics.cpp](App/control/MecanumKinematics.cpp) | `mecanumTargets()` 只依赖本次输入，无需保存历史数据，用普通函数实现。输入是前进和右移的 m/s、左旋的 rad/s，输出为四轮 RPM。换算采用已测量的 60 mm 轮径、185 mm 轴距和 204 mm 轮距。 |
| [WheelController.hpp](App/control/WheelController.hpp) · [WheelController.cpp](App/control/WheelController.cpp) | 每个对象保存自己的上次计数、滤波转速、积分、当前占空比和失速计时。按 `updateMeasurement()` → `calculateDuty()` → `approachDuty()` 阅读。 |

### C 和 C++ 如何衔接

- **C 调 C++**　`main.c` 包含 `app_main.h`。C++ 编译时，头文件用 `extern "C"` 约定函数的链接名称，让 C 入口能找到 `app_main.cpp` 中的实现。C 文件无需认识任何 C++ 类。
- **C++ 调 C**　`app_main.cpp` 通过 `hal/` 下的头文件调用各 C 模块。底盘和单轮控制器接收计数与时间，返回控制结果，因此电脑端测试可以跳过 HAL。
- **新增源文件**　在根目录 [CMakeLists.txt](CMakeLists.txt) 的 `target_sources` 中加入新写的 `.c` 或 `.cpp`。仅新增被包含的头文件通常不用改源文件列表。

## Core 和构建文件

| 文件 | 用途 |
| --- | --- |
| [main.h](Core/Inc/main.h) · [main.c](Core/Src/main.c) | 引脚名称、系统时钟、外设初始化、主循环和错误处理 |
| [stm32f1xx_hal_msp.c](Core/Src/stm32f1xx_hal_msp.c) | HAL 初始化外设时调用，配置外设时钟、TIM4 输出引脚、USART1 的 PA9、PA10 和 USART1 中断 |
| [stm32f1xx_it.h](Core/Inc/stm32f1xx_it.h) · [stm32f1xx_it.c](Core/Src/stm32f1xx_it.c) | 中断函数声明与入口，包括系统节拍、串口、编码器外部中断 |
| [stm32f1xx_hal_conf.h](Core/Inc/stm32f1xx_hal_conf.h) | 启用 HAL 模块，配置时钟常量等公共选项 |
| [system_stm32f1xx.c](Core/Src/system_stm32f1xx.c) · [启动汇编](startup_stm32f103xb.s) | 复位入口、中断向量表、系统早期初始化和内核时钟变量 |
| [syscalls.c](Core/Src/syscalls.c) · [sysmem.c](Core/Src/sysmem.c) | C 运行库使用的底层系统调用和堆空间管理 |
| [CubeMX 配置](stm32-mecanum-car-cpp.ioc) · [生成代码的构建清单](cmake/stm32cubemx/CMakeLists.txt) | 保存外设配置，组织 Core、HAL 和启动文件的编译 |
| [构建预设](CMakePresets.json) · [Arm GCC 工具链](cmake/gcc-arm-none-eabi.cmake) · [链接脚本](STM32F103xx_FLASH.ld) | 选择构建类型、指定交叉编译器、分配 Flash 和 RAM |

## 安卓端文件与数据流

Java 源码在 `android-app/src/app/cubeshuttle/remote/`。从手机发出指令和从车上接收日志，走的是两个方向。

~~~text
下发    MainActivity → DriveCommand（摇杆）→ BluetoothLink → BleSerial → 小车
回传    小车 → BleSerial → BluetoothLink 的 telemetry 回调 → MainActivity → 屏幕显示、DriveLog → CSV
~~~

| 文件 | 用途 |
| --- | --- |
| [MainActivity.java](android-app/src/app/cubeshuttle/remote/MainActivity.java) | 界面、扫描设备、摇杆和按钮事件、解析 @RPM、显示转速与导出日志。原地旋转按钮发送 Q 或 E 加三位速度值。 |
| [DriveCommand.java](android-app/src/app/cubeshuttle/remote/DriveCommand.java) | 摇杆死区与方向选择。普通模式按推杆距离计算百分比，限速模式受设定上限约束，定速模式使用设定值。 |
| [CarTelemetryView.java](android-app/src/app/cubeshuttle/remote/CarTelemetryView.java) | 按实测 RPM 绘制四轮动画，并显示 IMU、纠偏、速度模式与逐轮故障状态。 |
| [BluetoothLink.java](android-app/src/app/cubeshuttle/remote/BluetoothLink.java) | 连接后先发 B，正常行驶时约每 50 ms 重发当前指令，并为每帧加换行符。 |
| [BleSerial.java](android-app/src/app/cubeshuttle/remote/BleSerial.java) | 负责 BLE 连接、GATT 特征读写与接收通知。 |
| [WheelTelemetry.java](android-app/src/app/cubeshuttle/remote/WheelTelemetry.java) | 解析 22 字段遥测，包括航向保持标志和逐轮故障掩码，同时兼容旧帧。 |
| [DriveLog.java](android-app/src/app/cubeshuttle/remote/DriveLog.java) · [BluetoothTrace.java](android-app/src/app/cubeshuttle/remote/BluetoothTrace.java) | 前者记录行驶数据并组织 CSV，后者记录蓝牙连接和通信诊断信息。 |
| [AndroidManifest.xml](android-app/AndroidManifest.xml) · [build-apk.ps1](android-app/build-apk.ps1) | 应用版本、权限和启动页面，以及 APK 编译、打包与签名。 |

## 想改参数时去哪里找

| 想改什么 | 文件和名称 |
| --- | --- |
| 平移上限、原地旋转速度、指令超时 | `MecanumChassis.hpp` 的 `MaximumWheelRpm`，以及 `DriveTask.cpp` 的  `MaximumYawRadPerSec`、`CommandTimeoutMs` |
| 四轮每圈编码器计数与符号 | `MecanumChassis.cpp` 的 `CountsPerTurn`，轮序为左前、右前、左后、右后 |
| PI 增益、前馈、滤波、加减速 | `WheelController.cpp` 的 `calculateDuty()`、`updateMeasurement()`、`approachDuty()` |
| 航向反馈时限和初始纠偏参数 | `HeadingSample.hpp` 的 `HeadingSampleMaxAgeMs`；`HeadingController.cpp` 的 `HeadingGain`、`MaxCorrectionRadPerSec` |
| 横移增益和修正速度上限 | `LateralController.cpp` 的 `PositionGain`、`MaximumCorrectionMps` 和 `MaximumCorrectionFraction` |
| 控制周期、失速判定时长 | `WheelController.hpp` 的 `ControlPeriodMs`、`feedbackFailed()` |
| 手机转速刷新与 CSV 字段 | 先看 `WheelTelemetry.cpp` 的 `publishWheelSpeeds()`。改变帧格式时同步检查 `WheelTelemetry.java` 的解析和 `DriveLog.java` 的表头。CSV 的 `imu_heading_deg` 是相对航向，向左为正。`imu_gyro_z_raw_dps` 是零偏修正前的角速度。`imu_heading_valid` 为 0 时角度与角速度留空，旧固件的三列均留空。当前 APK 为 v3.0.9。CSV 同时保留 `unix_ms`、`local_time` 和 `elapsed_ms`，可导出航向与编码器横移状态。 |


## 跟着 F025 读代码

1. [main.c](Core/Src/main.c) 初始化 GPIO、TIM4、USART1 和 I²C2，调用 App_Init，然后在主循环调用 App_Loop。[app_main.h](App/app_main.h) 用 extern "C" 声明跨语言入口。
2. 硬件模块用 HAL 读编码器与 MPU6050、收发串口和输出 PWM。[app_main.cpp](App/app_main.cpp) 在主循环协调通信和控制，底盘无需知道蓝牙或串口的实现。
3. [CommandParser.cpp](App/comm/CommandParser.cpp) 逐字节接收 F025，在回车或换行时生成前进 25% 的 [Command](App/comm/Command.hpp)。未知或超长帧会被丢弃，不刷新超时计时。
4. [DriveTask.cpp](App/task/DriveTask.cpp) 把前进 25% 换算成车身目标速度，并交给底盘。[MecanumKinematics.hpp](App/control/MecanumKinematics.hpp) 计算四轮目标，再按车上反馈符号转换。日志顺序为左前、右前、左后、右后，没有航向和横移修正时对应 +25、−25、−25、+25 RPM。平移指令满档对应 100 RPM 的基准轮速。
5. 每隔约 10 ms，主循环读取四轮计数，底盘调用四个 [WheelController](App/control/WheelController.cpp) 实例。各自计算转速、滤波、前馈、PI 和输出斜坡。前馈给出基础占空比，PI 依据实测误差修正。
6. 底盘检查全部反馈后统一提交输出。目标绝对值至少 8 RPM、同向输出至少 23% 且沿目标方向的实测速度低于 1 RPM，持续 450 ms 时锁定全车刹车。排除故障后发送 U 解锁。每 200 ms 尝试回传一帧 @RPM。

## 编码器横移闭环

[LateralController.cpp](App/control/LateralController.cpp) 在约 10 ms 的控制周期里读取四轮脉冲增量，换算出车身前进和横移的距离，再用 MPU6050 的相对航向将这两段位移投影到起步坐标。累计的向右位移为正，控制器按比例给出反方向的横移速度。麦轮解算会同时使用遥控指令、航向修正和横移修正，四轮转速 PI 执行算出的目标 RPM。

前进或后退时默认启用横移闭环。停车、换向、手动横移、原地转向或航向失效时结束当前直行段。下一段以新的位置和航向为基准。横移增益为 1.5 s⁻¹，修正速度最多 0.020 m/s，且最多为当前前进或后退速度的 20%。

| CSV 字段 | 含义 |
| --- | --- |
| encoder_lateral_active | 1 表示横移闭环运行中，0 表示当前未启用 |
| encoder_lateral_mm | 相对本段起步直线的横移估算，向右为正 |
| lateral_correction_mm_per_s | 麦轮解算使用的横移修正速度，向右为正 |


## MPU6050 航向闭环

[技术文档](docs/技术文档-更新/技术文档.md)的第 2.4 节和第 3.2 节说明了 I²C2、供电、轴向及航向估计。CubeMX 生成 PB10/PB11、100 kHz I²C2 和两个 I²C 中断的配置。

~~~text
MPU6050 → Mpu6050.c → app_main.cpp → HeadingEstimator → HeadingSample
                                                           ↓
              四轮 PI ← 四轮目标 ← 麦轮运动学 ← 航向角速度修正
~~~

1. [Mpu6050.c](App/hal/Mpu6050.c) 核对器件 ID、唤醒设备、设置传感器参数，通过中断读取三轴加速度和三轴角速度。回调只报告事务结果。主循环负责超时恢复和重试。
2. [HeadingEstimator.cpp](App/control/HeadingEstimator.cpp) 连续收集 150 个水平地面停车时的稳定样本，标定竖直方向和陀螺仪零偏。行驶时把角速度投影到该方向，再按实际采样间隔积分得到相对航向。
3. 应用层将 [HeadingSample](App/control/HeadingSample.hpp) 传给底盘。底盘平移时，[HeadingController](App/control/HeadingController.cpp) 锁定第一个有效航向并计算角速度修正。重复发送平移指令也沿用同一个目标。原地旋转、停止或刹车会解除航向保持。
4. 未接模块、标定中或样本过期时，底盘以零航向修正运行原来的四轮速度闭环。样本间隔达到 100 ms 时，估计器重新标定。

MPU6050 积分提供短时相对航向，用来抑制车头偏转。长时间积分会漂移。横向位移由编码器估算，航向用于坐标投影和车头纠偏。

## 手机操作和指令

普通模式按摇杆行程决定速度。界面的平移和旋转档位 1–100% 映射为固件指令的 3–100%，行驶日志保留实际发送的指令。限速与定速只能启用一种，各自记住本次使用中的设定。两种模式都可用左侧滑块或车身数字弹窗设定速度。限速模式的摇杆行程映射到设定的速度上限，松手回中停车。定速模式下摇杆只选方向，松手保持，点中心停车。切换模式会取消之前的运动指令。三点菜单可设置旋转速度，默认界面设定 40%。当前遥测帧和仪表状态见[技术文档](docs/技术文档-更新/技术文档.md)。

| 指令 | 动作 |
| --- | --- |
| F、R、G、L 后接三位数字 000 至 100 | 前进、后退、右移、左移 |
| Q、E | 兼容原地左旋、右旋指令，默认速度 40% |
| Q、E 后接三位数字 000 至 100 | 原地左旋、右旋，按单轮上限的百分比调速 |
| S | 减速停止 |
| B、U | 立即刹车并锁定、解锁并保持停止 |

运动中若 1 秒未收到有效运动或停止指令，底盘清零输出。旧 T 帧会被忽略，不能用它停车。

## 编译和调试

使用本目录的 [CubeMX 工程](stm32-mecanum-car-cpp.ioc)，保留 main 函数和 USER CODE。App 目录手工维护。编码器 GPIO、EXTI、USART1、I²C2 和 NVIC 在 `.ioc` 中维护，由 CubeMX 生成 `Core/` 中的初始化和中断入口。板级代码实现 HAL 回调来累计编码器计数，并负责运行时收发、错误恢复和 PWM 输出。重新生成后检查根 CMakeLists.txt 的 CXX、C++17、App 源文件及包含路径。

在配置好 Arm GNU Toolchain（arm-none-eabi）、CMake 3.22+ 和 Ninja 的终端中执行

~~~sh
cmake --preset Debug
cmake --build --preset Debug
~~~

固件在 build/Debug/stm32-mecanum-car-cpp.elf。交付时把两处 Debug 换成 Release，使用 `build/Release/stm32-mecanum-car-cpp.hex` 烧录。两种构建都启用编码器横移闭环。VS Code 实时监视可添加 car_target_rpm、car_measured_rpm、output、car_feedback_faults、motion_timeout_count。暂停时展开 chassis 查看各轮积分。

## 设计参考

参考 [ros2_control 的硬件和控制器分工](https://control.ros.org/rolling/doc/getting_started/getting_started.html#architecture) 与 [C++ Core Guidelines C.4](https://isocpp.github.io/CppCoreGuidelines/CppCoreGuidelines#c4-make-a-function-a-member-only-if-it-needs-direct-access-to-the-representation-of-a-class)。底盘和单轮控制器各自维护状态，无状态运动学使用普通函数。工程直接运行在 STM32 上，无 ROS 运行时依赖。

## 构建 Android 应用

在 Windows PowerShell 中从项目根目录运行以下命令。示例使用 JDK 21、Android SDK Platform 35 和 Build Tools 35.0.0。将 `$sdk` 改为本机 SDK 目录，确保 `JAVA_HOME` 指向 JDK。

~~~powershell
$sdk = 'C:\Android'
.\android-app\build-apk.ps1 `
  -PlatformJar "$sdk\platforms\android-35\android.jar" `
  -BuildTools "$sdk\build-tools\35.0.0" `
  -BuildDirectory .\build\android `
  -OutputApk .\build\car-remote.apk
~~~

脚本会在构建目录生成本地调试签名并校验 APK。请保留自己的调试密钥，以便后续覆盖安装。源码仓库不包含签名密钥、APK 或固件二进制文件。
