#include "BluetoothSerial.h"

static UART_HandleTypeDef *uart;
// HAL 每次接收一个字节，完成后由中断回调将它放入队列。
static uint8_t rx_byte;
static volatile uint8_t rx_queue[64];  // 串口中断写入字节，主循环按顺序取出。
// 读写下标在队首和队尾之间循环，发送标志由中断在发完后清除。
static volatile uint8_t rx_write, rx_read;
static volatile uint8_t tx_busy;

static volatile uint32_t uart_error_count;

// 中断只收字节，指令解析和电机控制留给主循环。
void HAL_UART_RxCpltCallback(UART_HandleTypeDef *huart)
{
    if (huart != uart || HAL_UART_GetError(huart) != HAL_UART_ERROR_NONE) {
        return;
    }
    // 算出写指针的下一格。如果会追上读指针，说明队列已满。
    uint8_t next = (rx_write + 1U) % sizeof rx_queue;
    if (next == rx_read) {
        ++uart_error_count;
    } else {
        rx_queue[rx_write] = rx_byte;
        rx_write = next;
    }
    // 重新登记一个字节的中断接收，等待下一个字符。
    if (HAL_UART_Receive_IT(uart, &rx_byte, 1) != HAL_OK) {
        ++uart_error_count;
    }
}

// 登记蓝牙串口的 HAL 错误，由主循环处理恢复和停车。
void HAL_UART_ErrorCallback(UART_HandleTypeDef *huart)
{
    if (huart == uart) {
        ++uart_error_count;
    }
}

// 整帧发送完成后释放发送标志，应用层才可以重用遥测缓冲区。
void HAL_UART_TxCpltCallback(UART_HandleTypeDef *huart)
{
    if (huart == uart) {
        tx_busy = 0;
    }
}


// 发现未处理的故障时丢弃排队数据，重启接收并通知应用层停车。
bool BluetoothSerial_RecoverError(void)
{
    static uint32_t handled_errors;
    if (handled_errors == uart_error_count) {
        return false;
    }
    // 重置接收队列时临时屏蔽 USART1 中断，避免回调同时写入队列。
    HAL_NVIC_DisableIRQ(USART1_IRQn);
    HAL_UART_AbortReceive(uart);
    // 清空旧队列。只有接收成功重启后，才记下已处理的故障次数。
    rx_read = rx_write;
    if (HAL_UART_Receive_IT(uart, &rx_byte, 1) == HAL_OK) {
        handled_errors = uart_error_count;
    }
    HAL_NVIC_EnableIRQ(USART1_IRQn);
    return true;
}

// 从接收队列取走最早的一个字节，队列为空时返回 false。
bool BluetoothSerial_ReadByte(char *byte)
{
    if (rx_read == rx_write) {
        return false;
    }
    *byte = (char)rx_queue[rx_read];
    rx_read = (rx_read + 1U) % sizeof rx_queue;
    return true;
}

// 查询上一次中断发送是否仍在进行。
bool BluetoothSerial_IsSending(void)
{
    return tx_busy != 0;
}

// 启动一次中断发送。调用方在发送完成前要保持这块缓冲区有效。
bool BluetoothSerial_Send(const char *report, uint16_t length)
{
    tx_busy = 1;
    if (HAL_UART_Transmit_IT(uart, (const uint8_t *)report, length) != HAL_OK) {
        tx_busy = 0;
        return false;
    }
    return true;
}

// 保存 CubeMX 初始化的串口句柄，登记第一个字节的中断接收。
void BluetoothSerial_Start(UART_HandleTypeDef *bluetooth)
{
    uart = bluetooth;
    if (HAL_UART_Receive_IT(uart, &rx_byte, 1) != HAL_OK) {
        Error_Handler();
    }
}
