#pragma once

#include <cstdint>

constexpr uint32_t HeadingSampleMaxAgeMs = 100;

struct HeadingSample {
    // 相对航向，车头从上方看逆时针转动为正。
    float angleRad = 0;
    // 传感器实际测量时的毫秒时刻，与 HAL_GetTick() 使用同一时基。
    uint32_t sampledAtMs = 0;
    // 读数准备好且可用时设为 true。角度为零也可能是有效读数。
    bool valid = false;
};
