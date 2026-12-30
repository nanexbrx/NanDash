package com.goldendash.launcher;

import android.widget.FrameLayout;

/** Layar Home: peta dan lagu di atas; jam, pintasan, volume, dan kecerahan di bawah. */
final class HomeScreen extends FrameLayout {
    final MapCard map;
    final SliderCard volume, brightness;
    final VoicePanel voice;

    HomeScreen(HomeActivity a) {
        super(a);
        map = Ui.add(this, new MapCard(a), 128, 12, 620, 440);
        Ui.add(this, new MediaCard(a), 760, 12, 508, 440);
        Ui.add(this, new ClockCard(a), 128, 464, 432, 244);
        Ui.add(this, new ShortcutsCard(a), 572, 464, 520, 244);
        volume = Ui.add(this, SliderCard.volume(a), 1104, 464, 76, 244);
        brightness = Ui.add(this, SliderCard.brightness(a), 1192, 464, 76, 244);
        voice = Ui.add(this, new VoicePanel(a, this), 760, 12, 508, 440);
    }
}
