package com.yunqi.renju;

/** 棋子颜色。 */
public enum PieceColor {

    BLACK,
    WHITE;

    public PieceColor other() {
        return this == BLACK ? WHITE : BLACK;
    }

    /** 聊天显示名（messages.game.black-name / white-name）。 */
    public String display(YunqiRenju plugin) {
        return plugin.raw("messages.game." + (this == BLACK ? "black-name" : "white-name"));
    }
}
