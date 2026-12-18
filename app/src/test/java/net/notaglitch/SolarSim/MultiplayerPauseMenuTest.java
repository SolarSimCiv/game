package net.notaglitch.SolarSim;

import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
public class MultiplayerPauseMenuTest {
    private static Object invoke(SimView game, String method, Class<?>[] parameters, Object... args)
            throws Exception {
        Method m = SimView.class.getDeclaredMethod(method, parameters);
        m.setAccessible(true);
        return m.invoke(game, args);
    }

    @Test
    public void multiplayerOffersDisconnectButNotReturnToTitle() throws Exception {
        TestDefaults.reset();
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        SimView game = (SimView) ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
        int width = 1080, height = 2340;
        game.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        game.layout(0, 0, width, height);

        // Fake hosting without binding any sockets or modifying real multiplayer state.
        Constructor<Net> constructor = Net.class.getDeclaredConstructor(boolean.class,
                String.class, String.class);
        constructor.setAccessible(true);
        Net net = constructor.newInstance(true, "TEST", "PauseMenuTest");
        game.coop = new Coop(game, net);
        game.galaxy = new Galaxy("PauseMenuTest", 21L, 0, 12, 15, 1, Galaxy.GEN);
        game.currentSystem = game.galaxy.systems.get(0);
        game.screen = 0;
        assertTrue(game.hasLiveCoop());

        game.openGamePauseMenu();
        assertTrue(game.gamePauseMenu);
        assertEquals(0, game.screen);
        assertEquals(6, invoke(game, "gamePauseActions", new Class<?>[0]));
        assertEquals("Back to Game", invoke(game, "gamePauseActionLabel",
                new Class<?>[]{int.class}, 0));
        assertEquals("Friends & Messages", invoke(game, "gamePauseActionLabel",
                new Class<?>[]{int.class}, 3));
        assertEquals("Disconnect", invoke(game, "gamePauseActionLabel",
                new Class<?>[]{int.class}, 5));

        for (int i = 0; i < 6; i++) {
            String label = (String) invoke(game, "gamePauseActionLabel",
                    new Class<?>[]{int.class}, i);
            assertFalse(label, label.toLowerCase().contains("return to title"));
        }

        // Closing the pause menu must leave the multiplayer session intact.
        game.closeGamePauseMenu();
        assertFalse(game.gamePauseMenu);
        assertSame(net, game.coop.net);
        assertEquals(0, game.screen);

        // The friends and messages popover opens from the pause menu, and back returns there.
        game.openGamePauseMenu();
        invoke(game, "gamePauseAction", new Class<?>[]{int.class}, 3);
        assertTrue(game.socialMenu);
        assertFalse(game.gamePauseMenu);
        assertTrue(game.onBack());
        assertFalse(game.socialMenu);
        assertTrue(game.gamePauseMenu);
        game.closeGamePauseMenu();

        // Disconnect is the only exit action: stop hosting and return to title.
        game.openGamePauseMenu();
        invoke(game, "gamePauseAction", new Class<?>[]{int.class}, 5);
        assertNull(game.coop);
        assertEquals(1, game.screen);
        assertFalse(game.gamePauseMenu);
    }
}