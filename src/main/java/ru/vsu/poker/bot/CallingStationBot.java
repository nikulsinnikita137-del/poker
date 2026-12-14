package ru.vsu.poker.bot;

import ru.vsu.poker.action.Action;
import ru.vsu.poker.game.PlayerView;

/** Самый простой бот: всегда уравнивает или пропускает ход, никогда не повышает и не сбрасывает. */
public final class CallingStationBot implements Bot {

    @Override
    public Action decide(PlayerView view) {
        return view.canCheck() ? new Action.Check() : new Action.Call();
    }
}
