package net.notaglitch.SolarSim;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.widget.EditText;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The game's own themed text prompt replaces the native dialogs: OK, Cancel, IME mirroring, variants. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 35, manifest = Config.NONE, qualifiers = "w891dp-h411dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TextPromptTest {
    static final String D = "build/test-output/shots/";
    MainActivity a; SimView v; Bitmap b; long t;

    void setup() {
        TestDefaults.reset();
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        v = (SimView) ((android.view.ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        int w = 2673, h = 1233;
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, 1073741824), android.view.View.MeasureSpec.makeMeasureSpec(h, 1073741824));
        v.layout(0, 0, w, h);
        b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        draw();
    }
    void draw() { v.draw(new Canvas(b)); }
    void shot(String name) throws Exception {
        draw(); new java.io.File(D).mkdirs();
        try (FileOutputStream f = new FileOutputStream(D + name + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, f); }
    }
    void tapAt(float x, float y) {
        t += 16; MotionEvent e = MotionEvent.obtain(0, t, 0, x, y, 0); v.onTouchEvent(e); e.recycle();
        t += 16; e = MotionEvent.obtain(0, t, 1, x, y, 0); v.onTouchEvent(e); e.recycle();
    }
    EditText ime() {
        android.view.ViewGroup root = a.findViewById(android.R.id.content);
        for (int i = 0; i < root.getChildCount(); i++) if (root.getChildAt(i) instanceof EditText) return (EditText) root.getChildAt(i);
        return null;
    }

    @Test public void textPromptOkCancelAndIme() throws Exception {
        setup();
        final String[] got = {null};
        a.editText("Player name (up to 32 characters)", "Captain", s -> got[0] = s);
        assertNotNull("in-game prompt opens", v.prompt);
        assertNull("no native dialog", org.robolectric.shadows.ShadowDialog.getLatestDialog());
        assertEquals("Captain", v.prompt.value());
        assertTrue("starts all selected", v.prompt.hasSelection());
        EditText f = ime();
        assertNotNull("hidden IME field is attached", f);
        assertTrue("IME field has focus for the soft keyboard", f.hasFocus());
        assertEquals("Captain", f.getText().toString());
        shot("prompt_01_text_selected");
        f.setText("Nova Prime"); // what the soft keyboard does
        f.setSelection(10);
        assertEquals("IME edits mirror into the prompt", "Nova Prime", v.prompt.value());
        assertEquals(10, v.prompt.caret);
        shot("prompt_02_text_typed");
        draw();
        tapAt(v.prompt.ok.centerX(), v.prompt.ok.centerY());
        assertEquals("OK answers with the text", "Nova Prime", got[0]);
        assertNull(v.prompt);
        assertFalse("IME field gives up focus", f.hasFocus());

        got[0] = null;
        a.editText("Galaxy name", "Old", s -> got[0] = s);
        draw();
        tapAt(v.prompt.cancel.centerX(), v.prompt.cancel.centerY());
        assertNull("Cancel on a text prompt answers nothing (as before)", got[0]);
        assertNull(v.prompt);

        a.editText("Galaxy name", "Old", s -> got[0] = s);
        ime().onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        assertEquals("the keyboard's Done key confirms", "Old", got[0]);

        got[0] = null;
        a.editText("Galaxy name", "Old", s -> got[0] = s);
        assertTrue(v.onBack());
        assertNull("Back cancels", got[0]);
        assertNull(v.prompt);
    }

    @Test public void passwordAndNumberVariants() throws Exception {
        setup();
        final String[] got = {null};
        a.editPassword("Password for Andromeda's server", s -> got[0] = s);
        assertEquals(TextPrompt.PASSWORD, v.prompt.kind);
        assertTrue("password field hides text",
                (ime().getInputType() & android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0);
        ime().setText("hunter2");
        assertEquals("", v.prompt.selected()); // never copied out
        shot("prompt_03_password");
        draw();
        tapAt(v.prompt.cancel.centerX(), v.prompt.cancel.centerY());
        assertEquals("password Cancel answers empty, as the old dialog did", "", got[0]);

        a.editNumber("Maximum players (2 to 32, including host)", "8", s -> got[0] = s);
        assertEquals(android.text.InputType.TYPE_CLASS_NUMBER, ime().getInputType());
        v.prompt.selectAll();
        v.prompt.insert("1a6!");
        assertEquals("numbers only", "16", v.prompt.value());
        shot("prompt_04_number");
        v.pc.key(android.view.KeyEvent.KEYCODE_ENTER, null, true);
        assertEquals("Enter confirms", "16", got[0]);
    }

    @Test public void chatLineKeepsTheStartAndShowsTheHint() throws Exception {
        setup();
        final String[] got = {null};
        a.chatLine("Global chat", "Message Global, or / for a command", "/", s -> got[0] = s);
        assertNotNull(v.prompt);
        assertEquals("/", v.prompt.value());
        assertFalse("the caret waits after the start text", v.prompt.hasSelection());
        assertEquals(1, v.prompt.caret);
        assertEquals("Message Global, or / for a command", v.prompt.hint);
        ime().setText("/help"); ime().setSelection(5);
        shot("prompt_06_chat");
        draw();
        tapAt(v.prompt.ok.centerX(), v.prompt.ok.centerY());
        assertEquals("/help", got[0]);
        a.chatLine("Global chat", "Message Global, or / for a command", "", s -> got[0] = s);
        shot("prompt_07_chat_hint");
        assertTrue(v.onBack());
    }

    @Test public void confirmBox() throws Exception {
        setup();
        final int[] yes = {0}, no = {0};
        v.showConfirm("Discord game invitation",
                "Join multiplayer galaxy ABC-DEF? Your current game will be saved before switching.",
                "Join", "Cancel", () -> yes[0]++, () -> no[0]++);
        shot("prompt_05_confirm");
        v.pc.key(android.view.KeyEvent.KEYCODE_ESCAPE, null, true);
        assertEquals(1, no[0]);
        assertEquals(0, yes[0]);
        v.showConfirm("Discord game invitation", "Join?", "Join", "Cancel", () -> yes[0]++, () -> no[0]++);
        draw();
        tapAt(v.prompt.ok.centerX(), v.prompt.ok.centerY());
        assertEquals(1, yes[0]);
    }
}
