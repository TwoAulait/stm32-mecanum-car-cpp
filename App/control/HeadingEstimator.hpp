#pragma once
#include "HeadingSample.hpp"
#include <array>

// 用静止时测得的竖直方向，将三轴角速度投影成车身航向角速度。
class HeadingEstimator {
public:
    void update(const float (&accelerationG)[3], const float (&angularRateDps)[3],
                uint32_t sampledAtMs, bool stationary);
    HeadingSample latest() const { return heading; }

private:
    void clearCalibration();
    void calibrate(const float (&accelerationG)[3], const float (&angularRateDps)[3],
                   uint32_t sampledAtMs, bool stationary);
    float projectedRate(const float (&angularRateDps)[3]) const;

    HeadingSample heading{};
    bool hasPreviousSample = false;
    uint32_t previousSampleMs = 0;
    unsigned calibrationCount = 0;
    std::array<float, 3> accelerationSum{};
    std::array<float, 3> gyroSum{};
    std::array<float, 3> initialAcceleration{};
    std::array<float, 3> initialGyro{};
    std::array<float, 3> upDirection{};
    std::array<float, 3> gyroBiasDps{};
    float previousRateDegreesPerSecond = 0;
};
