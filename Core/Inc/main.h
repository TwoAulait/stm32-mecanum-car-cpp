/* USER CODE BEGIN Header */
/**
  ******************************************************************************
  * @file           : main.h
  * @brief          : Header for main.c file.
  *                   This file contains the common defines of the application.
  ******************************************************************************
  * @attention
  *
  * Copyright (c) 2026 STMicroelectronics.
  * All rights reserved.
  *
  * This software is licensed under terms that can be found in the LICENSE file
  * in the root directory of this software component.
  * If no LICENSE file comes with this software, it is provided AS-IS.
  *
  ******************************************************************************
  */
/* USER CODE END Header */

/* Define to prevent recursive inclusion -------------------------------------*/
#ifndef __MAIN_H
#define __MAIN_H

#ifdef __cplusplus
extern "C" {
#endif

/* Includes ------------------------------------------------------------------*/
#include "stm32f1xx_hal.h"

/* Private includes ----------------------------------------------------------*/
/* USER CODE BEGIN Includes */

/* USER CODE END Includes */

/* Exported types ------------------------------------------------------------*/
/* USER CODE BEGIN ET */

/* USER CODE END ET */

/* Exported constants --------------------------------------------------------*/
/* USER CODE BEGIN EC */

/* USER CODE END EC */

/* Exported macro ------------------------------------------------------------*/
/* USER CODE BEGIN EM */

/* USER CODE END EM */

void HAL_TIM_MspPostInit(TIM_HandleTypeDef *htim);

/* Exported functions prototypes ---------------------------------------------*/
void Error_Handler(void);

/* USER CODE BEGIN EFP */

/* USER CODE END EFP */

/* Private defines -----------------------------------------------------------*/
#define AIN1_FR_Pin GPIO_PIN_0
#define AIN1_FR_GPIO_Port GPIOA
#define AIN2_FR_Pin GPIO_PIN_1
#define AIN2_FR_GPIO_Port GPIOA
#define BIN1_FL_Pin GPIO_PIN_2
#define BIN1_FL_GPIO_Port GPIOA
#define BIN2_FL_Pin GPIO_PIN_3
#define BIN2_FL_GPIO_Port GPIOA
#define CIN1_RL_Pin GPIO_PIN_4
#define CIN1_RL_GPIO_Port GPIOA
#define CIN2_RL_Pin GPIO_PIN_5
#define CIN2_RL_GPIO_Port GPIOA
#define DIN1_RR_Pin GPIO_PIN_6
#define DIN1_RR_GPIO_Port GPIOA
#define DIN2_RR_Pin GPIO_PIN_7
#define DIN2_RR_GPIO_Port GPIOA
#define ENC_FL_A_Pin GPIO_PIN_0
#define ENC_FL_A_GPIO_Port GPIOB
#define ENC_FL_A_EXTI_IRQn EXTI0_IRQn
#define ENC_FR_A_Pin GPIO_PIN_1
#define ENC_FR_A_GPIO_Port GPIOB
#define ENC_FR_A_EXTI_IRQn EXTI1_IRQn
#define ENC_FL_B_Pin GPIO_PIN_12
#define ENC_FL_B_GPIO_Port GPIOB
#define ENC_FR_B_Pin GPIO_PIN_13
#define ENC_FR_B_GPIO_Port GPIOB
#define ENC_RL_B_Pin GPIO_PIN_14
#define ENC_RL_B_GPIO_Port GPIOB
#define ENC_RR_B_Pin GPIO_PIN_15
#define ENC_RR_B_GPIO_Port GPIOB
#define ENC_RL_A_Pin GPIO_PIN_8
#define ENC_RL_A_GPIO_Port GPIOA
#define ENC_RL_A_EXTI_IRQn EXTI9_5_IRQn
#define ENC_RR_A_Pin GPIO_PIN_15
#define ENC_RR_A_GPIO_Port GPIOA
#define ENC_RR_A_EXTI_IRQn EXTI15_10_IRQn
#define STBY_Pin GPIO_PIN_5
#define STBY_GPIO_Port GPIOB
#define PWMA_FR_Pin GPIO_PIN_6
#define PWMA_FR_GPIO_Port GPIOB
#define PWMB_FL_Pin GPIO_PIN_7
#define PWMB_FL_GPIO_Port GPIOB
#define PWMC_RL_Pin GPIO_PIN_8
#define PWMC_RL_GPIO_Port GPIOB
#define PWMD_RR_Pin GPIO_PIN_9
#define PWMD_RR_GPIO_Port GPIOB

/* USER CODE BEGIN Private defines */

/* USER CODE END Private defines */

#ifdef __cplusplus
}
#endif

#endif /* __MAIN_H */
