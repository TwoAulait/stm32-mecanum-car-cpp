#include "WheelEncoders.h"
#include "main.h"
#include "WheelOrder.h"

// 用 A 相引脚识别哪个车轮触发中断，再读取对应车轮的 B 相。
typedef struct {
    uint16_t phaseA;
    GPIO_TypeDef *phaseBPort;
    uint16_t phaseB;
} EncoderPins;

/* 左前、右前、左后、右后。引脚标签由 CubeMX 生成。 */
static const EncoderPins encoders[WheelCount] = {
    {ENC_FL_A_Pin, ENC_FL_B_GPIO_Port, ENC_FL_B_Pin},
    {ENC_FR_A_Pin, ENC_FR_B_GPIO_Port, ENC_FR_B_Pin},
    {ENC_RL_A_Pin, ENC_RL_B_GPIO_Port, ENC_RL_B_Pin},
    {ENC_RR_A_Pin, ENC_RR_B_GPIO_Port, ENC_RR_B_Pin},
};
// 每轮累计脉冲由 EXTI 中断更新，主循环按控制周期读取。
static volatile uint32_t encoder_count[WheelCount];

// 累计接收异常的次数，由主循环据此判断是否需要恢复串口。

void HAL_GPIO_EXTI_Callback(uint16_t pin)
{
    // HAL 已清除 A 相的中断挂起位，在这里读取 B 相并更新计数。
    for (unsigned wheel = 0; wheel < WheelCount; ++wheel) {
        const EncoderPins *encoder = &encoders[wheel];
        if (pin == encoder->phaseA) {
            if (HAL_GPIO_ReadPin(encoder->phaseBPort, encoder->phaseB) == GPIO_PIN_SET) {
                ++encoder_count[wheel];
            } else {
                --encoder_count[wheel];
            }
            return;
        }
    }
}


// 读取指定车轮的累计计数，留给单轮控制器计算一段时间内的计数差。
uint32_t WheelEncoders_ReadCount(unsigned wheel)
{
    return encoder_count[wheel];
}
