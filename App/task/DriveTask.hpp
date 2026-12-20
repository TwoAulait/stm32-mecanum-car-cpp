#pragma once

#include "comm/Command.hpp"
#include "control/MecanumChassis.hpp"

// 管理遥控指令和失联停车。底盘自己处理四轮速度与反馈故障。
class DriveTask {
public:
    explicit DriveTask(MecanumChassis &vehicle);

    void initialize(uint32_t nowMs);
    void accept(const Command &command, uint32_t nowMs);
    void stopForCommunicationError();
    void checkTimeout(uint32_t nowMs);
    uint32_t timeoutCount() const { return commandTimeouts; }

private:
    MecanumChassis &chassis;
    uint32_t lastCommandMs = 0;
    uint32_t commandTimeouts = 0;
};
