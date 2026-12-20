#include "DriveTask.hpp"

namespace {
constexpr uint32_t CommandTimeoutMs = 1000;
// 平移和原地旋转都按轮速上限换算速度。
constexpr float MaximumTranslationMps = MaximumWheelRpm * WheelRadiusM / RadiansPerSecondToRpm;
constexpr float MaximumYawRadPerSec = MaximumTranslationMps / CenterToAxlesM;
}

DriveTask::DriveTask(MecanumChassis &vehicle) : chassis(vehicle)
{
}

void DriveTask::initialize(uint32_t nowMs)
{
    lastCommandMs = nowMs;
    commandTimeouts = 0;
}

// 决定指令何时允许执行，并将手机档位换成车身目标速度。
void DriveTask::accept(const Command &command, uint32_t nowMs)
{
    if (command.action == Action::Lock) {
        chassis.lockBrake();
        return;
    }
    if (command.action == Action::Unlock) {
        chassis.unlockBrake();
        return;
    }
    if (chassis.state().brakeLocked || command.percent > 100) {
        return;
    }

    const float speedFraction = command.percent / 100.0f;
    const float speedMps = MaximumTranslationMps * speedFraction;
    ChassisVelocity velocity{};
    switch (command.action) {
        case Action::Forward:
            velocity.forwardMps = speedMps;
            break;
        case Action::Reverse:
            velocity.forwardMps = -speedMps;
            break;
        case Action::Right:
            velocity.rightMps = speedMps;
            break;
        case Action::Left:
            velocity.rightMps = -speedMps;
            break;
        case Action::RotateLeft:
            velocity.leftYawRadPerSec = MaximumYawRadPerSec * speedFraction;
            break;
        case Action::RotateRight:
            velocity.leftYawRadPerSec = -MaximumYawRadPerSec * speedFraction;
            break;
        case Action::Stop:
            // 三个运动分量均为零，由轮速控制器按斜坡减速。
            break;
        default:
            return;
    }
    chassis.requestVelocity(velocity);
    lastCommandMs = nowMs;
}

void DriveTask::stopForCommunicationError()
{
    // 串口出错时立即清零，若已有刹车锁定则继续保持。
    chassis.brake();
}

// 默认一秒收不到有效运动或停止指令就清零输出。
void DriveTask::checkTimeout(uint32_t nowMs)
{
    if (nowMs - lastCommandMs >= CommandTimeoutMs) {
        if (chassis.hasMotionRequest()) {
            ++commandTimeouts;
        }
        chassis.brake();
        lastCommandMs = nowMs;
    }
}
