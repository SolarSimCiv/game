package net.notaglitch.SolarSim;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** The character creator on a phone or tablet */
public final class CreatorActivity extends Activity implements PeopleCreator.Host {
    PeopleCreator creator;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        creator = new PeopleCreator(this, System.nanoTime());
        setContentView(new Screen(this));
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::goBack);
    }

    private void goBack() { if (!creator.back()) finish(); }

    @SuppressWarnings("deprecation") @Override public void onBackPressed() { goBack(); }

    final class Screen extends View {
        private final long start = SystemClock.uptimeMillis();

        Screen(Context c) { super(c); }

        @SuppressWarnings("deprecation") @Override public WindowInsets onApplyWindowInsets(WindowInsets in) {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                creator.padding(i.left, i.top, i.right, i.bottom);
            } else creator.padding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        }

        @Override protected void onDraw(Canvas canvas) {
            creator.draw(canvas, getWidth(), getHeight(), getResources().getDisplayMetrics().density, (SystemClock.uptimeMillis() - start) / 1000f);
            postInvalidateOnAnimation();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> creator.down(e.getX(), e.getY());
                case MotionEvent.ACTION_MOVE -> creator.move(e.getX(), e.getY());
                case MotionEvent.ACTION_UP -> { creator.up(e.getX(), e.getY()); performClick(); }
                case MotionEvent.ACTION_CANCEL -> creator.cancel();
                default -> { }
            }
            return true;
        }

        @Override public boolean performClick() { return super.performClick(); }

        @Override public boolean onGenericMotionEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_SCROLL) return super.onGenericMotionEvent(e);
            creator.wheel(e.getX(), e.getY(), -e.getAxisValue(MotionEvent.AXIS_VSCROLL));
            return true;
        }
    }

    private final NameField keys = new NameField();
    @Override public NamePrompt.Ime ime() { return keys; }

    /** the soft keyboard for the prompt, as the game does it: a hidden field takes what is typed and mirrors it into the prompt */
    private final class NameField implements NamePrompt.Ime {
        private EditText field;
        private NamePrompt bound;
        private boolean pushing;

        private EditText field() {
            if (field != null) return field;
            field = new EditText(CreatorActivity.this) {
                @Override protected void onSelectionChanged(int start, int end) {
                    super.onSelectionChanged(start, end);
                    mirror();
                }
            };
            field.setSingleLine(true);
            field.setAlpha(0f);
            field.setBackground(null);
            field.setCursorVisible(false);
            field.setTextSize(1);
            field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(NamePrompt.MAX_LEN)});
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
            field.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable s) { mirror(); }
            });
            field.setOnEditorActionListener((v, action, e) -> {
                if (bound == null) return false;
                bound.ok();
                return true;
            });
            field.setOnKeyListener((v, code, e) -> { // a real keyboard's
                if (bound == null || e.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_ESCAPE) { bound.cancel(); return true; }
                if (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER) { bound.ok(); return true; }
                return false;
            });
            addContentView(field, new FrameLayout.LayoutParams(1, 1));
            return field;
        }

        private void mirror() { if (!pushing && bound != null) bound.fromIme(field.getText(), field.getSelectionStart(), field.getSelectionEnd()); }

        @Override public void open(NamePrompt p) {
            EditText f = field();
            if (bound != p) { bound = p; update(p); }
            f.setVisibility(View.VISIBLE);
            f.requestFocus();
            f.post(() -> { if (bound == p) getSystemService(InputMethodManager.class).showSoftInput(f, InputMethodManager.SHOW_IMPLICIT); });
        }

        @Override public void update(NamePrompt p) {
            if (field == null || bound != p) return;
            pushing = true;
            try {
                if (!p.value().contentEquals(field.getText())) field.setText(p.value());
                field.setSelection(p.selMin(), p.selMax());
            } finally { pushing = false; }
        }

        @Override public void close(NamePrompt p) {
            if (field == null || bound != p) return;
            bound = null;
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
            field.setText("");
            field.clearFocus();
            field.setVisibility(View.GONE);
        }
    }

    @Override public String savePicture(Bitmap b, String name) {
        try {
            if (Build.VERSION.SDK_INT >= 29) { // into the gallery; needs no permission
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, name + ".png");
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/People Creator");
                Uri to = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                try (OutputStream out = getContentResolver().openOutputStream(to)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
                return "Saved to your gallery, in People Creator";
            }
            File dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
            File to = new File(dir, name + ".png");
            for (int i = 2; to.exists(); i++) to = new File(dir, name + " " + i + ".png");
            try (OutputStream out = new FileOutputStream(to)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
            return "Saved to " + to;
        } catch (Exception e) { return "Could not save the picture: " + e.getMessage(); }
        finally { b.recycle(); }
    }

    @Override public String load() { return getSharedPreferences("people", MODE_PRIVATE).getString("all", null); }
    @Override public void store(String all) { getSharedPreferences("people", MODE_PRIVATE).edit().putString("all", all).apply(); }
}
