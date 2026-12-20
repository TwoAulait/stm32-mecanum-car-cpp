#pragma once
#include "HeadingSample.hpp"
#include <cstdint>
#include "MecanumKinematics.hpp"

typedef std::array<uint32_t, WheelCount> EncoderCounts;

// 每段直行以起步位置和车头方向为基准，向右的横移为正。
class LateralController {
public:
    void reset();
    float update(const ChassisVelocity &command, const EncoderCounts &positions,
                 const int32_t countsPerTurn[WheelCount], const HeadingSample &heading, uint32_t nowMs);
    float estimatedRightM() const { return rightM; }
    bool isActive() const { return direction != 0; }

private:
    EncoderCounts previousPositions{};
    float initialHeading = 0;
    float previousHeading = 0;
    float rightM = 0;
    int direction = 0;
};
