#pragma once

#include <array>
#include "WheelOrder.h"

// 四轮目标转速统一按左前、右前、左后、右后排列，单位 RPM。
typedef std::array<float, WheelCount> WheelSpeeds;

// 使用车身坐标描述运动。向前、向右和向左旋转分别为正。
struct ChassisVelocity {
    float forwardMps = 0;
    float rightMps = 0;
    float leftYawRadPerSec = 0;
};

// 用车轮半径、半轴距与半轮距之和，以及 RPM 换算系数完成车身速度到轮速的换算。
constexpr float WheelRadiusM = 0.030f;
constexpr float CenterToAxlesM = (0.185f + 0.204f) / 2.0f;
constexpr float RadiansPerSecondToRpm = 60.0f / 6.283185307f;

// 叠加平移和旋转对各轮的影响，得到四轮目标 RPM。
WheelSpeeds mecanumTargets(const ChassisVelocity &velocity, float maxWheelRpm);
