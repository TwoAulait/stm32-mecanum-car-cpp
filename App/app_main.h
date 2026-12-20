#pragma once
#include "main.h"

#ifdef __cplusplus
extern "C" {
#endif

// 上电后调用一次，定时器、串口和 I²C2 由 CubeMX 初始化。
void App_Init(TIM_HandleTypeDef *pwm, UART_HandleTypeDef *bluetooth, I2C_HandleTypeDef *imuBus);
// 在主循环中调用，处理指令、保护、控制和遥测。
void App_Loop(void);

#ifdef __cplusplus
}
#endif
