#include "Mpu6050.h"

enum {
    // AD0 接地时 7 位地址为 0x68，传给 HAL 时左移一位。
    MpuAddress = 0x68 << 1,
    WhoAmIRegister = 0x75,
    Mpu6050Identity = 0x68,
    Mpu6500Identity = 0x70,
    PowerManagementRegister = 0x6B,
    SampleRateRegister = 0x19,
    AccelXHighRegister = 0x3B,
    ConfigBytes = 4,
    SampleBytes = 14,
    ReadIntervalMs = 10,
    TransferTimeoutMs = 15,
    ProbeRetryMs = 1000,
    WakeDelayMs = 100
};

typedef enum {
    ReadIdentity,
    WakeSensor,
    ConfigureSample,
    ReadSample
} SensorStep;

typedef enum {
    TransferIdle,
    TransferPending,
    TransferComplete,
    TransferFailed
} TransferState;

static I2C_HandleTypeDef *bus;
static SensorStep step;
static volatile TransferState transferState;
static volatile uint32_t receivedAtMs;
static uint32_t transferStartedMs;
// 保留最近一次读到的芯片 ID，方便实时监视。
static volatile uint8_t imu_who_am_i;
static uint32_t waitStartedMs;
static uint32_t waitMs;
// 中断会继续使用缓冲区，传输结束前主循环不会覆盖它。
static uint8_t bytes[SampleBytes];

static void waitBeforeNextTransfer(uint32_t nowMs, uint32_t delayMs)
{
    waitStartedMs = nowMs;
    waitMs = delayMs;
}

void Mpu6050_Start(I2C_HandleTypeDef *i2c, uint32_t nowMs)
{
    bus = i2c;
    imu_who_am_i = 0;
    step = ReadIdentity;
    transferState = TransferIdle;
    waitBeforeNextTransfer(nowMs, WakeDelayMs);
}

// 如果传输挂起或总线忙超时，恢复 I²C2 外设后重新探测。
static void retryProbe(uint32_t nowMs, bool resetBus)
{
    if (resetBus) {
        HAL_I2C_DeInit(bus);
        __HAL_RCC_I2C2_FORCE_RESET();
        __HAL_RCC_I2C2_RELEASE_RESET();
        HAL_I2C_Init(bus);
    }
    step = ReadIdentity;
    transferState = TransferIdle;
    waitBeforeNextTransfer(nowMs, ProbeRetryMs);
}

// 每次只启动一个 I²C 事务，在完成回调之后才推进下一步。
static HAL_StatusTypeDef startTransfer(void)
{
    switch (step) {
        case ReadIdentity:
            return HAL_I2C_Mem_Read_IT(bus, MpuAddress, WhoAmIRegister, I2C_MEMADD_SIZE_8BIT, bytes, 1);
        case WakeSensor:
            // 退出睡眠，并使用陀螺仪时钟。
            bytes[0] = 0x01;
            return HAL_I2C_Mem_Write_IT(bus, MpuAddress, PowerManagementRegister, I2C_MEMADD_SIZE_8BIT, bytes, 1);
        case ConfigureSample:
            // 连续写入分频、低通和量程。陀螺仪以 200 Hz 更新，量程为 ±250 °/s。
            bytes[0] = 4;
            bytes[1] = 3;
            bytes[2] = 0;  // 陀螺仪 ±250 °/s
            bytes[3] = 0;  // 加速度计 ±2 g
            return HAL_I2C_Mem_Write_IT(bus, MpuAddress, SampleRateRegister, I2C_MEMADD_SIZE_8BIT,
                                       bytes, ConfigBytes);
        case ReadSample:
            // 从 ACCEL_X 开始连续读取三轴加速度、温度与三轴角速度。
            return HAL_I2C_Mem_Read_IT(bus, MpuAddress, AccelXHighRegister, I2C_MEMADD_SIZE_8BIT,
                                      bytes, SampleBytes);
    }
    return HAL_ERROR;
}

// 把两字节的寄存器读数转成有符号整数。
static int32_t readSignedWord(unsigned index)
{
    int32_t raw = (int32_t)bytes[index] * 256 + bytes[index + 1];
    return raw >= 32768 ? raw - 65536 : raw;
}

// 检查器件型号、唤醒、设置量程，最后进入周期读取。
static bool finishTransfer(uint32_t nowMs, Mpu6050Sample *sample)
{
    transferState = TransferIdle;
    switch (step) {
        case ReadIdentity:
            imu_who_am_i = bytes[0];
            if (bytes[0] != Mpu6050Identity && bytes[0] != Mpu6500Identity) {
                retryProbe(nowMs, false);
                return false;
            }
            step = WakeSensor;
            waitBeforeNextTransfer(nowMs, 0);
            break;
        case WakeSensor:
            step = ConfigureSample;
            waitBeforeNextTransfer(nowMs, WakeDelayMs);
            break;
        case ConfigureSample:
            step = ReadSample;
            waitBeforeNextTransfer(nowMs, ReadIntervalMs);
            break;
        case ReadSample: {
            for (unsigned axis = 0; axis < 3; ++axis) {
                sample->accelerationG[axis] = readSignedWord(2 * axis) / 16384.0f;
                sample->angularRateDps[axis] = readSignedWord(8 + 2 * axis) / 131.0f;
            }
            sample->sampledAtMs = receivedAtMs;
            waitBeforeNextTransfer(transferStartedMs, ReadIntervalMs);
            return true;
        }
    }
    return false;
}

bool Mpu6050_Poll(uint32_t nowMs, Mpu6050Sample *sample)
{
    switch (transferState) {
        case TransferPending:
            if (nowMs - transferStartedMs >= TransferTimeoutMs) {
                retryProbe(nowMs, true);
            }
            return false;
        case TransferFailed:
            retryProbe(nowMs, HAL_I2C_GetState(bus) != HAL_I2C_STATE_READY);
            return false;
        case TransferComplete:
            return finishTransfer(nowMs, sample);
        case TransferIdle:
            break;
    }

    if (nowMs - waitStartedMs < waitMs) {
        return false;
    }
    // 先看总线是否空闲，避免进入 HAL 内部等待 BUSY 清除的分支。
    if (__HAL_I2C_GET_FLAG(bus, I2C_FLAG_BUSY)) {
        if (nowMs - waitStartedMs - waitMs >= TransferTimeoutMs) {
            retryProbe(nowMs, true);
        }
        return false;
    }

    transferStartedMs = nowMs;
    transferState = TransferPending;
    if (startTransfer() != HAL_OK) {
        transferState = TransferFailed;
    }
    return false;
}

// 中断只记录传输结果。解析读数与计算航向留给主循环。
void HAL_I2C_MemRxCpltCallback(I2C_HandleTypeDef *i2c)
{
    if (i2c == bus && transferState == TransferPending) {
        receivedAtMs = HAL_GetTick();
        transferState = TransferComplete;
    }
}

void HAL_I2C_MemTxCpltCallback(I2C_HandleTypeDef *i2c)
{
    if (i2c == bus && transferState == TransferPending) {
        transferState = TransferComplete;
    }
}

void HAL_I2C_ErrorCallback(I2C_HandleTypeDef *i2c)
{
    if (i2c == bus && transferState == TransferPending) {
        transferState = TransferFailed;
    }
}
