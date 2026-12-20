#pragma once
#include "main.h"

#ifdef __cplusplus
extern "C" {
#endif

// 设置刹车并启动 CubeMX 已配置的四路 PWM。
void MotorOutput_Start(TIM_HandleTypeDef *pwm);
// 将带方向符号的占空比写给电机，零表示刹车。
void MotorOutput_Set(unsigned wheel, int16_t duty);

#ifdef __cplusplus
}
#endif
