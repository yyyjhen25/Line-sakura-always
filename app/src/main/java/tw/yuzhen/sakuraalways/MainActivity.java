package tw.yuzhen.sakuraalways;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** Settings for the LINE overlay: what falls, and how big, fast and dense it is. */
public final class MainActivity extends Activity {

  private static final int COLOR_BG = Color.rgb(255, 247, 249);
  private static final int COLOR_TITLE = Color.rgb(120, 45, 75);
  private static final int COLOR_TEXT = Color.rgb(70, 45, 55);
  private static final int COLOR_ACCENT = Color.rgb(216, 84, 130);
  private static final int COLOR_PREVIEW_BG = Color.rgb(20, 20, 20);

  private String effect;
  private int sizePercent;
  private int speedPercent;
  private int densityPercent;

  private SakuraView preview;
  private final List<Button> effectButtons = new ArrayList<>();
  private final List<String> effectValues = new ArrayList<>();
  private SeekBar sizeSeek;
  private SeekBar speedSeek;
  private SeekBar densitySeek;
  private TextView sizeValue;
  private TextView speedValue;
  private TextView densityValue;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);

    EffectSettings saved = EffectSettings.loadCached(this);
    effect = saved.effect;
    sizePercent = saved.sizePercent;
    speedPercent = saved.speedPercent;
    densityPercent = saved.densityPercent;

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(24), dp(24), dp(24), dp(32));
    root.setBackgroundColor(COLOR_BG);

    TextView title = text("Sakura Always 🌸", 30, COLOR_TITLE, true);
    root.addView(title);
    TextView subtitle = text("讓 LINE 聊天室整年飄著你喜歡的東西。", 16, COLOR_TEXT, false);
    subtitle.setPadding(0, dp(4), 0, dp(16));
    root.addView(subtitle);

    root.addView(buildPreview());
    root.addView(sectionLabel("飄落效果"));
    root.addView(buildEffectPicker());

    sizeValue = new TextView(this);
    speedValue = new TextView(this);
    densityValue = new TextView(this);
    sizeSeek =
        addSlider(root, "大小", EffectSettings.MIN_SIZE, EffectSettings.MAX_SIZE, sizePercent,
            sizeValue, value -> sizePercent = value);
    speedSeek =
        addSlider(root, "速度", EffectSettings.MIN_SPEED, EffectSettings.MAX_SPEED, speedPercent,
            speedValue, value -> speedPercent = value);
    densitySeek =
        addSlider(root, "密度", EffectSettings.MIN_DENSITY, EffectSettings.MAX_DENSITY,
            densityPercent, densityValue, value -> densityPercent = value);

    TextView note =
        text("設定會自動儲存，回到 LINE 聊天室就會套用；LINE 正在執行時也會即時更新。雨滴是細長的雨絲，不是大顆 Q 版水滴。", 14,
            COLOR_TEXT, false);
    note.setPadding(0, dp(12), 0, dp(4));
    root.addView(note);

    Button openLine = new Button(this);
    openLine.setText("開啟 LINE 看效果");
    openLine.setOnClickListener(
        view -> {
          Intent intent = getPackageManager().getLaunchIntentForPackage(EffectSettings.LINE_PACKAGE);
          if (intent == null) {
            Toast.makeText(this, "找不到 LINE", Toast.LENGTH_SHORT).show();
          } else {
            startActivity(intent);
          }
        });
    root.addView(openLine, spacedParams(dp(16)));

    Button reset = new Button(this);
    reset.setText("恢復預設（櫻花・100%）");
    reset.setOnClickListener(view -> resetSettings());
    root.addView(reset, spacedParams(dp(8)));

    TextView help =
        text(
            "\nNPatch 非 Root 使用方式：\n"
                + "• Local 模式：安裝本模組後，在 NPatch 管理器啟用並把 LINE 加入作用域，強制停止後重開 LINE。\n"
                + "• Integrated／Knot 打包模式：先備份聊天記錄，重新打包 LINE 時同時嵌入 Knot 與 Sakura Always，並保持 MicroG 支援開啟。更新模組後也要重新打包，設定才會生效。",
            14,
            COLOR_TEXT,
            false);
    root.addView(help);

    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(COLOR_BG);
    scroll.addView(root);
    setContentView(scroll);

    refreshEffectButtons();
    applySettings(false);
  }

  private View buildPreview() {
    FrameLayout frame = new FrameLayout(this);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(COLOR_PREVIEW_BG);
    bg.setCornerRadius(dp(20));
    frame.setBackground(bg);
    frame.setClipToOutline(true);

    preview = new SakuraView(this);
    preview.setClickable(false);
    preview.setFocusable(false);
    frame.addView(
        preview,
        new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

    TextView label = text("預覽", 13, Color.argb(170, 255, 255, 255), false);
    FrameLayout.LayoutParams labelParams =
        new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
    labelParams.gravity = Gravity.BOTTOM | Gravity.END;
    labelParams.setMargins(0, 0, dp(14), dp(10));
    frame.addView(label, labelParams);

    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(240));
    frame.setLayoutParams(params);
    return frame;
  }

  private View buildEffectPicker() {
    LinearLayout column = new LinearLayout(this);
    column.setOrientation(LinearLayout.VERTICAL);
    LinearLayout row1 = new LinearLayout(this);
    LinearLayout row2 = new LinearLayout(this);
    row1.addView(effectButton("櫻花 🌸", EffectSettings.EFFECT_SAKURA));
    row1.addView(effectButton("雪花 ❄️", EffectSettings.EFFECT_SNOW));
    row1.addView(effectButton("楓葉 🍁", EffectSettings.EFFECT_MAPLE));
    row2.addView(effectButton("雨滴 🌧️", EffectSettings.EFFECT_RAIN));
    row2.addView(effectButton("關閉", EffectSettings.EFFECT_OFF));
    column.addView(row1);
    column.addView(row2);
    return column;
  }

  private Button effectButton(String label, String value) {
    Button button = new Button(this);
    button.setText(label);
    button.setTextSize(16);
    button.setAllCaps(false);
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(0, dp(52), 1f);
    params.setMargins(dp(4), dp(4), dp(4), dp(4));
    button.setLayoutParams(params);
    button.setOnClickListener(
        view -> {
          effect = value;
          refreshEffectButtons();
          applySettings(true);
        });
    effectButtons.add(button);
    effectValues.add(value);
    return button;
  }

  private void refreshEffectButtons() {
    for (int i = 0; i < effectButtons.size(); i++) {
      boolean selected = effectValues.get(i).equals(effect);
      Button button = effectButtons.get(i);
      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(dp(14));
      bg.setColor(selected ? COLOR_ACCENT : Color.WHITE);
      bg.setStroke(dp(1), selected ? COLOR_ACCENT : Color.rgb(232, 205, 214));
      button.setBackground(bg);
      button.setTextColor(selected ? Color.WHITE : COLOR_TEXT);
    }
  }

  private interface SliderListener {
    void onValue(int value);
  }

  private SeekBar addSlider(
      LinearLayout root, String label, int min, int max, int initial, TextView valueView,
      SliderListener listener) {
    LinearLayout header = new LinearLayout(this);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setPadding(0, dp(18), 0, 0);
    TextView name = text(label, 17, COLOR_TITLE, true);
    header.addView(
        name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
    valueView.setText(initial + "%");
    valueView.setTextSize(16);
    valueView.setTextColor(COLOR_TEXT);
    header.addView(valueView);
    root.addView(header);

    SeekBar seek = new SeekBar(this);
    seek.setMax(max - min);
    seek.setProgress(initial - min);
    seek.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          @Override
          public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            int value = min + progress;
            valueView.setText(value + "%");
            listener.onValue(value);
            if (fromUser) applySettings(false);
          }

          @Override
          public void onStartTrackingTouch(SeekBar seekBar) {}

          @Override
          public void onStopTrackingTouch(SeekBar seekBar) {
            applySettings(true);
          }
        });
    root.addView(seek);
    return seek;
  }

  private void resetSettings() {
    effect = EffectSettings.EFFECT_SAKURA;
    sizePercent = 100;
    speedPercent = 100;
    densityPercent = 100;
    sizeSeek.setProgress(100 - EffectSettings.MIN_SIZE);
    speedSeek.setProgress(100 - EffectSettings.MIN_SPEED);
    densitySeek.setProgress(100 - EffectSettings.MIN_DENSITY);
    refreshEffectButtons();
    applySettings(true);
  }

  private void applySettings(boolean broadcast) {
    EffectSettings settings = new EffectSettings(effect, sizePercent, speedPercent, densityPercent);
    settings.saveCached(this);
    if (preview != null) preview.setSettings(settings);
    if (broadcast) {
      Intent intent = new Intent(EffectSettings.ACTION_SETTINGS_CHANGED);
      intent.setPackage(EffectSettings.LINE_PACKAGE);
      intent.putExtras(settings.toBundle());
      sendBroadcast(intent);
    }
  }

  private TextView sectionLabel(String label) {
    TextView view = text(label, 17, COLOR_TITLE, true);
    view.setPadding(0, dp(20), 0, dp(4));
    return view;
  }

  private TextView text(String value, int sizeSp, int color, boolean bold) {
    TextView view = new TextView(this);
    view.setText(value);
    view.setTextSize(sizeSp);
    view.setTextColor(color);
    if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
    return view;
  }

  private LinearLayout.LayoutParams spacedParams(int topMargin) {
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    params.topMargin = topMargin;
    return params;
  }

  private int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }
}
