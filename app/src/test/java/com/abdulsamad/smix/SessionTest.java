/* Copyright (C) 2026 Abdul Samad. SPDX-License-Identifier: GPL-3.0-only */
package com.abdulsamad.smix;

import android.os.Bundle;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.session.MediaSession;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = Smix.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class SessionTest {
    // Exercise the actual service with a stopped player. No buffers or network.
    @Test public void offlineQueueLifecycle() {
        var owner = Robolectric.buildService(SoundService.class).create();
        try {
            var service = owner.get();
            var info = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
                    service.getPackageName(), 1001, 1234, 1, 1, true, new Bundle(), false);
            var session = service.onGetSession(info);
            assertNotNull(session.getToken());
            var player = session.getPlayer();
            var items = new ArrayList<MediaItem>();
            for (int i = 0; i < 5; i++) {
                var song = new Track("local" + i, "Track " + i, "Artist", "", 200);
                items.add(SoundServiceKt.media(song, i == 4));
            }
            player.setMediaItems(items);
            assertEquals(Player.STATE_IDLE, player.getPlaybackState());
            assertEquals(5, player.getMediaItemCount());
            assertEquals("local0", player.getCurrentMediaItem().mediaId);
            assertTrue(SoundServiceKt.picked(player.getMediaItemAt(4)));
            assertFalse(SoundServiceKt.picked(player.getMediaItemAt(2)));
            player.moveMediaItem(2, 1);
            player.seekToNextMediaItem();
            assertEquals("local2", player.getCurrentMediaItem().mediaId);
            player.removeMediaItem(3);
            assertEquals(4, player.getMediaItemCount());
            assertTrue(SoundServiceKt.picked(player.getMediaItemAt(3)));
            player.seekToPreviousMediaItem();
            assertEquals("local0", player.getCurrentMediaItem().mediaId);
            assertEquals(200, SoundServiceKt.track(player.getCurrentMediaItem()).getSeconds());
            player.clearMediaItems();
            assertEquals(0, player.getMediaItemCount());
        } finally {
            owner.destroy();
        }
    }
}
