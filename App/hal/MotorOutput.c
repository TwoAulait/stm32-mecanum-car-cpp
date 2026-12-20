#include "MotorOutput.h"
#include "WheelOrder.h"

static TIM_HandleTypeDef *timer;

// 保存单轮的 PWM 通道、方向引脚以及驱动方向的符号。
typedef struct {
    uint32_t channel;
    uint16_t in1;
    uint16_t in2;
    int8_t polarity;
} WheelPins;

/* 车轮数组统一按左前、右前、左后、右后排列。
 * 架空车轮核对极性，驱动正方向定义为 IN1 高、IN2 低。 */
static const WheelPins wheels[WheelCount] = {
    {TIM_CHANNEL_2, BIN1_FL_Pin, BIN2_FL_Pin, -1},
    {TIM_CHANNEL_1, AIN1_FR_Pin, AIN2_FR_Pin,  1},
    {TIM_CHANNEL_3, CIN1_RL_Pin, CIN2_RL_Pin, -1},
    {TIM_CHANNEL_4, DIN1_RR_Pin, DIN2_RR_Pin,  1},
};

// 把带符号的占空比转成驱动器的方向电平和 PWM 比较值。
void MotorOutput_Set(unsigned index, int16_t duty)
{
    const WheelPins *wheel = &wheels[index];
    // 先按实际安装方向修正正负号，再取绝对值作为 PWM 占空比。
    int16_t drive = duty * wheel->polarity;
    uint32_t magnitude = (uint32_t)(drive < 0 ? -drive : drive);
    uint32_t ticks = (__HAL_TIM_GET_AUTORELOAD(timer) + 1U) * magnitude / 100U;  // 把占空比百分数换算成定时器比较值。

    // 两个方向引脚都置高时刹车，换向前先经过零占空比。
    HAL_GPIO_WritePin(GPIOA, wheel->in1, drive >= 0 ? GPIO_PIN_SET : GPIO_PIN_RESET);
    HAL_GPIO_WritePin(GPIOA, wheel->in2, drive <= 0 ? GPIO_PIN_SET : GPIO_PIN_RESET);
    __HAL_TIM_SET_COMPARE(timer, wheel->channel, ticks);
}

// 定时器由 CubeMX 配置。先设为刹车，再启动各轮输出和驱动使能。
void MotorOutput_Start(TIM_HandleTypeDef *pwm)
{
    timer = pwm;
    for (unsigned wheel = 0; wheel < WheelCount; ++wheel) {
        MotorOutput_Set(wheel, 0);
        if (HAL_TIM_PWM_Start(timer, wheels[wheel].channel) != HAL_OK) {
            Error_Handler();
        }
    }
    HAL_GPIO_WritePin(STBY_GPIO_Port, STBY_Pin, GPIO_PIN_SET);
}
