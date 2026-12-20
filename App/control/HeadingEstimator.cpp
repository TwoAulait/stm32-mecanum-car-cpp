#include "HeadingEstimator.hpp"
#include <cmath>

namespace {
constexpr unsigned CalibrationSamples = 150;
constexpr float MinimumStationaryAccelerationG = 0.85f;
constexpr float MaximumStationaryAccelerationG = 1.15f;
constexpr float MaxCalibrationAccelChangeG = 0.06f;
constexpr float MaxCalibrationGyroChangeDps = 3.0f;
constexpr float MaxCalibrationRateDps = 35.0f;
constexpr float DegreesToRadians = 0.01745329252f;
constexpr float FullTurnRad = 6.283185307f;
}

void HeadingEstimator::calibrate(const float (&accelerationG)[3], const float (&angularRateDps)[3],
                                 uint32_t sampledAtMs, bool stationary)
{
    if (!stationary) {
        clearCalibration();
        return;
    }

    float magnitudeSquared = 0;
    float rateSquared = 0;
    float accelerationChangeSquared = 0;
    float rateChangeSquared = 0;
    for (unsigned axis = 0; axis < upDirection.size(); ++axis) {
        if (calibrationCount == 0) {
            initialAcceleration[axis] = accelerationG[axis];
            initialGyro[axis] = angularRateDps[axis];
        }
        const float accelerationChange = accelerationG[axis] - initialAcceleration[axis];
        const float rateChange = angularRateDps[axis] - initialGyro[axis];
        magnitudeSquared += accelerationG[axis] * accelerationG[axis];
        rateSquared += angularRateDps[axis] * angularRateDps[axis];
        accelerationChangeSquared += accelerationChange * accelerationChange;
        rateChangeSquared += rateChange * rateChange;
    }
    if (magnitudeSquared < MinimumStationaryAccelerationG * MinimumStationaryAccelerationG
        || magnitudeSquared > MaximumStationaryAccelerationG * MaximumStationaryAccelerationG
        || rateSquared > MaxCalibrationRateDps * MaxCalibrationRateDps
        || accelerationChangeSquared > MaxCalibrationAccelChangeG * MaxCalibrationAccelChangeG
        || rateChangeSquared > MaxCalibrationGyroChangeDps * MaxCalibrationGyroChangeDps) {
        clearCalibration();
        return;
    }

    for (unsigned axis = 0; axis < upDirection.size(); ++axis) {
        accelerationSum[axis] += accelerationG[axis];
        gyroSum[axis] += angularRateDps[axis];
    }
    if (++calibrationCount == CalibrationSamples) {
        const float norm = std::sqrt(accelerationSum[0] * accelerationSum[0]
                                     + accelerationSum[1] * accelerationSum[1]
                                     + accelerationSum[2] * accelerationSum[2]);
        for (unsigned axis = 0; axis < upDirection.size(); ++axis) {
            upDirection[axis] = accelerationSum[axis] / norm;
            gyroBiasDps[axis] = gyroSum[axis] / CalibrationSamples;
        }
        previousRateDegreesPerSecond = projectedRate(angularRateDps);
        heading = {0, sampledAtMs, true};
    }
}

void HeadingEstimator::clearCalibration()
{
    calibrationCount = 0;
    accelerationSum.fill(0);
    gyroSum.fill(0);
}

float HeadingEstimator::projectedRate(const float (&angularRateDps)[3]) const
{
    float rate = 0;
    for (unsigned axis = 0; axis < upDirection.size(); ++axis) {
        rate += (angularRateDps[axis] - gyroBiasDps[axis]) * upDirection[axis];
    }
    return rate;
}

void HeadingEstimator::update(const float (&accelerationG)[3], const float (&angularRateDps)[3],
                              uint32_t sampledAtMs, bool stationary)
{
    for (unsigned axis = 0; axis < upDirection.size(); ++axis) {
        if (!std::isfinite(accelerationG[axis]) || !std::isfinite(angularRateDps[axis])) {
            return;
        }
    }
    const uint32_t elapsedMs = sampledAtMs - previousSampleMs;
    if (hasPreviousSample && elapsedMs == 0) {
        return;
    }
    if (hasPreviousSample && elapsedMs >= HeadingSampleMaxAgeMs) {
        heading = {};
        clearCalibration();
    }
    previousSampleMs = sampledAtMs;
    hasPreviousSample = true;

    if (!heading.valid) {
        calibrate(accelerationG, angularRateDps, sampledAtMs, stationary);
        return;
    }

    // 固定使用停车时标定的轴，避免将行驶加速度误当成安装角变化。
    const float rateDegreesPerSecond = projectedRate(angularRateDps);
    const float averageRate = (previousRateDegreesPerSecond + rateDegreesPerSecond) * 0.5f;
    heading.angleRad = std::remainder(
        heading.angleRad + averageRate * DegreesToRadians * elapsedMs * 0.001f, FullTurnRad);
    heading.sampledAtMs = sampledAtMs;
    previousRateDegreesPerSecond = rateDegreesPerSecond;
}
