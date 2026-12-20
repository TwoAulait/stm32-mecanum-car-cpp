#include "app_main.h"
#include "control/HeadingEstimator.hpp"
#include "control/MecanumChassis.hpp"
#include "hal/BluetoothSerial.h"
#include "hal/MotorOutput.h"
#include "hal/Mpu6050.h"
#include "hal/WheelEncoders.h"
#include "comm/CommandParser.hpp"
#include "comm/WheelTelemetry.hpp"
#include "task/DriveTask.hpp"
#include <cmath>

static MecanumChassis chassis;
static DriveTask driveTask(chassis);
static CommandParser parser;
static HeadingEstimator headingEstimator;

static uint32_t lastControlMs;

// 保留 VS Code 监视窗口中的变量名，控制算法只读写底盘内部状态。
static volatile float car_measured_rpm[WheelCount];
static volatile float car_target_rpm[WheelCount];
static volatile uint32_t car_feedback_faults;
static volatile uint32_t motion_timeout_count;
static volatile int16_t output[WheelCount];
static volatile bool imu_heading_valid;
static volatile float imu_heading_rad;
static volatile float imu_gyro_z_dps;
static volatile bool lateral_feedback_active;
static volatile float lateral_estimate_m;
static volatile float lateral_correction_mps;

// 按左前、右前、左后、右后的顺序读出累计脉冲，供当前控制周期使用。
static EncoderCounts readEncoders()
{
    EncoderCounts positions{};
    for (unsigned i = 0; i < WheelCount; ++i) {
        positions[i] = WheelEncoders_ReadCount(i);
    }
    return positions;
}

// 将底盘状态同步给 VS Code，只有占空比变化时才更新硬件。
static void applyOutputs()
{
    const ChassisState &state = chassis.state();
    for (unsigned i = 0; i < WheelCount; ++i) {
        car_target_rpm[i] = state.targetRpm[i];
        car_measured_rpm[i] = state.measuredRpm[i];
        if (state.duty[i] != output[i]) {
            output[i] = state.duty[i];
            MotorOutput_Set(i, state.duty[i]);
        }
    }
    car_feedback_faults = state.feedbackFaults;
    lateral_feedback_active = state.lateralFeedbackActive;
    lateral_estimate_m = state.lateralEstimateM;
    lateral_correction_mps = state.lateralCorrectionMps;
    motion_timeout_count = driveTask.timeoutCount();
}

// 从串口队列取出字符，收到完整且有效的指令后才交给任务层。
static void readCommands(uint32_t nowMs)
{
    // 发现串口故障时立即停车，并丢弃接收中的残缺指令。
    if (BluetoothSerial_RecoverError()) {
        driveTask.stopForCommunicationError();
        parser.discardFrame();
        return;
    }
    // 每轮主循环最多处理 16 个字节，为测速和保护逻辑留出执行时间。
    char byte;
    for (unsigned i = 0; i < 16 && BluetoothSerial_ReadByte(&byte); ++i) {
        Command command{};
        if (parser.push(byte, command)) {
            driveTask.accept(command, nowMs);
        }
    }
}

// 没有电机输出且四轮接近静止时，才允许收集零偏样本。
static bool wheelsAreStill()
{
    const ChassisState &state = chassis.state();
    for (unsigned wheel = 0; wheel < WheelCount; ++wheel) {
        if (state.targetRpm[wheel] != 0 || state.duty[wheel] != 0
            || std::abs(state.measuredRpm[wheel]) >= 1.0f) {
            return false;
        }
    }
    return true;
}

// 每轮主循环推进 I²C。只用新样本更新航向估计，旧样本不会重复积分。
static void updateHeading(uint32_t nowMs)
{
    Mpu6050Sample sample{};
    if (Mpu6050_Poll(nowMs, &sample)) {
        imu_gyro_z_dps = sample.angularRateDps[2];
        headingEstimator.update(sample.accelerationG, sample.angularRateDps,
                                sample.sampledAtMs, wheelsAreStill());
    }
}

// CubeMX 初始化外设后启动硬件，并记录编码器的初始计数。
extern "C" void App_Init(TIM_HandleTypeDef *pwm, UART_HandleTypeDef *bluetooth,
                         I2C_HandleTypeDef *imuBus)
{
    BluetoothSerial_Start(bluetooth);
    MotorOutput_Start(pwm);
    lastControlMs = HAL_GetTick();
    Mpu6050_Start(imuBus, lastControlMs);
    chassis.initialize(readEncoders());
    driveTask.initialize(lastControlMs);
}

// 每轮主循环都检查超时和新指令，并在到达控制周期时计算下一组轮速输出。
extern "C" void App_Loop()
{
    uint32_t nowMs = HAL_GetTick();
    driveTask.checkTimeout(nowMs);
    readCommands(nowMs);
    updateHeading(nowMs);

    // 回调可能刚收到一个时间戳更新的样本，重新取当前时刻。
    nowMs = HAL_GetTick();
    HeadingSample headingSample = headingEstimator.latest();
    headingSample.valid = headingSample.valid && nowMs - headingSample.sampledAtMs < HeadingSampleMaxAgeMs;
    // 用实际经过的时间算转速，主循环尚未到控制周期时跳过这次计算。
    uint32_t elapsedMs = nowMs - lastControlMs;
    if (elapsedMs >= ControlPeriodMs) {
        lastControlMs = nowMs;
        imu_heading_valid = headingSample.valid;
        imu_heading_rad = headingSample.angleRad;
        chassis.update(readEncoders(), elapsedMs, nowMs, headingSample);
    }
    // 急停和通信错误需在当前主循环生效。
    applyOutputs();
    publishWheelSpeeds(chassis.state(), headingSample, imu_gyro_z_dps, nowMs);
}
