package com.gly091020.winefoxlittlemaidfix;

import com.github.tartaricacid.touhoulittlemaid.api.ILittleMaid;
import com.github.tartaricacid.touhoulittlemaid.api.LittleMaidExtension;
import com.github.tartaricacid.touhoulittlemaid.client.animation.HardcodedAnimationManger;
import com.gly091020.winefoxlittlemaidfix.client.OldMaidAnimationBridge;

@LittleMaidExtension
public class WineFoxLittleMaidFixPlugin implements ILittleMaid {
    @Override
    public void addHardcodeAnimation(HardcodedAnimationManger manger) {
        manger.addMaidAnimation(new OldMaidAnimationBridge());
    }
}
