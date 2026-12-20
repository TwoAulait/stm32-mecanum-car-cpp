#pragma once
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// 读取 EXTI 回调维护的累计脉冲。测速由控制层计算。
uint32_t WheelEncoders_ReadCount(unsigned wheel);

#ifdef __cplusplus
}
#endif
