#pragma once
#include "Command.hpp"

// 保留尚未收齐的串口字符，等到帧结束后再解析。
class CommandParser {
public:
    // 接收一个字符。收到完整有效的指令时填入 command 并返回 true。
    bool push(char byte, Command &command);
    // 清除残缺帧并等待结束符，使下一帧能从头接收。
    void discardFrame();

private:
    bool decode(Command &command) const;
    char frame[4]{};
    unsigned length = 0;
    bool discarding = false;
};
