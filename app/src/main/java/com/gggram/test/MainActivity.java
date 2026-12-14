package com.gggram.test;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.text.InputType;
import java.util.*;

public class MainActivity extends Activity {
    private LinearLayout root, favoritesBox;
    private EditText hexInput, favoriteInput;
    private Spinner fontSpinner;
    private final List<String> favorites = new ArrayList<>();
    private android.content.SharedPreferences prefs;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("gggram_test", MODE_PRIVATE);
        favorites.addAll(prefs.getStringSet("favorites", new HashSet<>()));
        buildUi();
    }

    private TextView text(String value, int size) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextSize(size); t.setTextColor(Color.BLACK);
        t.setPadding(0, 10, 0, 10);
        return t;
    }

    private Button button(String value, Runnable action) {
        Button b = new Button(this); b.setText(value);
        b.setOnClickListener(v -> action.run()); return b;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 28, 20, 24); scroll.addView(root);
        setContentView(scroll);

        root.addView(text("GGgram — тестовая версия", 24));
        root.addView(text("Это отдельный прототип. Telegram пока не подключён.", 14));

        root.addView(text("1. Цвет интерфейса (HEX)", 18));
        hexInput = new EditText(this); hexInput.setSingleLine(true);
        hexInput.setHint("#6750A4"); hexInput.setText("#6750A4");
        root.addView(hexInput);
        root.addView(button("Применить цвет", () -> {
            String value = hexInput.getText().toString().trim();
            try {
                if (!value.startsWith("#")) value = "#" + value;
                int color = Color.parseColor(value);
                root.setBackgroundColor(color);
                Toast.makeText(this, "Цвет применён", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Неверный HEX-код", Toast.LENGTH_SHORT).show();
            }
        }));

        root.addView(text("2. Шрифт", 18));
        fontSpinner = new Spinner(this);
        String[] fonts = {"Обычный", "Засечки", "Моноширинный", "Рукописный"};
        fontSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, fonts));
        root.addView(fontSpinner);
        root.addView(button("Применить шрифт к заголовку", () -> {
            TextView title = (TextView) root.getChildAt(1);
            int choice = fontSpinner.getSelectedItemPosition();
            Typeface typeface = choice == 1 ? Typeface.SERIF :
                choice == 2 ? Typeface.MONOSPACE :
                choice == 3 ? Typeface.create("cursive", Typeface.NORMAL) : Typeface.DEFAULT;
            title.setTypeface(typeface);
        }));

        root.addView(text("3. Избранное (локальный тест)", 18));
        favoriteInput = new EditText(this); favoriteInput.setHint("Напиши заметку или сообщение");
        root.addView(favoriteInput);
        root.addView(button("Добавить в Избранное", () -> {
            String item = favoriteInput.getText().toString().trim();
            if (item.isEmpty()) return;
            favorites.add(item); favoriteInput.setText(""); saveFavorites(); renderFavorites();
        }));
        favoritesBox = new LinearLayout(this); favoritesBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(favoritesBox);
        renderFavorites();

        root.addView(text("4. GGgram Plus — локальный переключатель", 18));
        Switch plus = new Switch(this); plus.setText("Включить тестовый режим Plus");
        plus.setPadding(0, 12, 0, 12); root.addView(plus);
        plus.setOnCheckedChangeListener((v, checked) ->
            Toast.makeText(this, checked ? "Тестовый Plus включён" : "Тестовый Plus выключен", Toast.LENGTH_SHORT).show());
        root.addView(text("Здесь Plus только демонстрирует локальный интерфейс и не открывает платные функции Telegram.", 13));
    }

    private void saveFavorites() {
        prefs.edit().putStringSet("favorites", new HashSet<>(favorites)).apply();
    }

    private void renderFavorites() {
        favoritesBox.removeAllViews();
        if (favorites.isEmpty()) favoritesBox.addView(text("Пока пусто.", 14));
        for (int i = 0; i < favorites.size(); i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView item = text("• " + favorites.get(i), 16);
            item.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(item);
            Button remove = new Button(this); remove.setText("Удалить");
            remove.setOnClickListener(v -> { favorites.remove(index); saveFavorites(); renderFavorites(); });
            row.addView(remove); favoritesBox.addView(row);
        }
    }
}
