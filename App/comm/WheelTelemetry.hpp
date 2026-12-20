#pragma once
#include "control/MecanumChassis.hpp"

// 串口空闲时在同一帧中发送轮速、航向和编码器横移闭环状态。
void publishWheelSpeeds(const ChassisState &state, const HeadingSample &heading,
                        float gyroZDegreesPerSecond, uint32_t nowMs);
