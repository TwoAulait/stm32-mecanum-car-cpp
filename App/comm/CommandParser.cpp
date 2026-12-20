#include "CommandParser.hpp"

// 放弃当前帧并忽略其剩余字符，直到遇到下一次换行。
void CommandParser::discardFrame()
{
    length = 0;
    discarding = true;
}

// 逐字节组装串口命令。只有读到回车或换行时才尝试交付指令。
bool CommandParser::push(char byte, Command &command)
{
    // 看到结束符后尝试解析，然后把缓冲区重置为可接收下一帧。
    if (byte == '\r' || byte == '\n') {
        const bool decoded = decode(command);
        length = 0;
        discarding = false;
        return decoded;
    }
    // 长度超出支持的四个字符时丢弃整帧，避免把残缺内容当成指令。
    if (length == sizeof frame) {
        discardFrame();
    }
    if (!discarding) {
        frame[length++] = byte;
    }
    return false;
}

// 校验完整帧，并把字符指令转换成底盘使用的动作和速度百分比。
bool CommandParser::decode(Command &command) const
{
    // 保留旧版单字符旋转指令，默认使用 40% 的旋转速度。
    if (length == 1) {
        switch (frame[0]) {
            case 'Q': command = {Action::RotateLeft, 40}; return true;
            case 'E': command = {Action::RotateRight, 40}; return true;
            case 'S': command = {Action::Stop}; return true;
            case 'B': command = {Action::Lock}; return true;
            case 'U': command = {Action::Unlock}; return true;
            default: return false;
        }
    }
    if (length != 4) {
        return false;
    }
    // 逐个检查后三位都是数字，再合成十进制百分比。
    unsigned percent = 0;
    for (unsigned i = 1; i < length; ++i) {
        if (frame[i] < '0' || frame[i] > '9') {
            return false;
        }
        percent = percent * 10 + (frame[i] - '0');
    }
    if (percent > 100) {
        return false;
    }
    // 四字符指令的首字符决定运动方向，其余三位为速度百分比。
    switch (frame[0]) {
        case 'F': command = {Action::Forward, percent}; return true;
        case 'R': command = {Action::Reverse, percent}; return true;
        case 'G': command = {Action::Right, percent}; return true;
        case 'L': command = {Action::Left, percent}; return true;
        case 'Q': command = {Action::RotateLeft, percent}; return true;
        case 'E': command = {Action::RotateRight, percent}; return true;
        default: return false;
    }
}
