#pragma once

// 底盘使用的动作类型，与串口字符分开表示。
enum class Action {
    Forward, Reverse, Left, Right, RotateLeft, RotateRight, Stop, Lock, Unlock
};

struct Command {
    Action action;
    // 平移或原地旋转的速度百分比，取值 0 到 100。
    unsigned percent = 0;
};
