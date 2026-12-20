#pragma once
#include "main.h"
#include <stdbool.h>

#ifdef __cplusplus
extern "C" {
#endif

// 在 CubeMX 已配置的 UART 上启动中断接收。
void BluetoothSerial_Start(UART_HandleTypeDef *bluetooth);
// 发现未处理的串口错误时尝试恢复，并通知应用停车。
bool BluetoothSerial_RecoverError(void);
// 队列中有字节时写到 byte 并返回 true。
bool BluetoothSerial_ReadByte(char *byte);
bool BluetoothSerial_IsSending(void);
// 发送完成前，调用方需保留这段数据。
bool BluetoothSerial_Send(const char *report, uint16_t length);

#ifdef __cplusplus
}
#endif
