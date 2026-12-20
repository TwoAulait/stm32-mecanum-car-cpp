#pragma once

#include "HeadingSample.hpp"

// 保存平移起步时的航向目标，计算围绕竖直轴的纠偏量。
class HeadingController {
public:
    // 样本无效时返回零。有效时返回左旋为正的角速度修正。
    float correctionRadPerSec(const HeadingSample &sample, uint32_t nowMs);
    // 丢弃旧航向目标，下一次有效更新时重新锁定。
    void reset();

private:
    float targetAngleRad = 0;
    bool hasTarget = false;
};
