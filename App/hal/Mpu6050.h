#pragma once
#include "main.h"
#include <stdbool.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct {
    float accelerationG[3];
    float angularRateDps[3];
    uint32_t sampledAtMs;
} Mpu6050Sample;

void Mpu6050_Start(I2C_HandleTypeDef *i2c, uint32_t nowMs);
// 在主循环推进通信。读到新样本时填写 sample 并返回 true。
bool Mpu6050_Poll(uint32_t nowMs, Mpu6050Sample *sample);

#ifdef __cplusplus
}
#endif
