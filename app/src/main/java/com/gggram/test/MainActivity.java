package com.gggram.test;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.text.Editable;
import android.text.TextWatcher;
import android.content.SharedPreferences;
import java.util.*;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private SessionStore sessionStore;
    private ApiClient api;
    private String accessToken;
    private String serverUrl = "";
    private String pendingEmail = "";
    private String connectionState = "Не подключено";
    private LinearLayout root, body;
    private int accent = Color.rgb(51,144,236);
    private String currentScreen = "Чаты";
    private final ArrayList<Chat> chats = new ArrayList<>();
    private final ArrayList<String> saved = new ArrayList<>();

    static class Chat {
        String name, message, time, emoji;
        int unread;
        Chat(String n, String m, String t, String e, int u) {
            name=n; message=m; time=t; emoji=e; unread=u;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("gggram", MODE_PRIVATE);
        sessionStore = new SessionStore(this);
        serverUrl = prefs.getString("server_url", "");
        accessToken = sessionStore.getToken();
        try { accent = Color.parseColor(prefs.getString("accent", "#3390EC")); } catch(Exception ignored) {}
        saved.addAll(prefs.getStringSet("saved", new HashSet<String>()));
        seedChats();
        if (serverUrl.isEmpty()) showServerSetup();
        else if (accessToken == null) showAuthScreen("Вход");
        else { initApi(); showScreen("Чаты"); }
    }

    private void showServerSetup() {
        root=vertical(); root.setBackgroundColor(Color.WHITE); setContentView(root);
        TextView title=label("Подключение GGgram",24,Color.BLACK); title.setTypeface(null,Typeface.BOLD); pad(title,22,32,22,10); root.addView(title);
        TextView info=label("Сначала укажи адрес размещённого сервера GGgram. Пока сервер не опубликован, регистрацию выполнить нельзя.",15,Color.DKGRAY); pad(info,22,8,22,18); root.addView(info);
        EditText url=new EditText(this); url.setSingleLine(true); url.setHint("https://твой-сервер.example"); url.setInputType( android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI); pad(url,18,8,18,8); root.addView(url);
        Button save=actionButton("Сохранить адрес",() -> {
            String value=url.getText().toString().trim();
            if (!value.startsWith("https://") && !value.startsWith("http://")) { Toast.makeText(this,"Укажи полный адрес с https://",Toast.LENGTH_LONG).show(); return; }
            try { api=new ApiClient(value); } catch(Exception e) { Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show(); return; }
            serverUrl=value.replaceAll("/+$",""); prefs.edit().putString("server_url",serverUrl).apply();
            api.request("/health",null,(data,error) -> { if(error!=null) Toast.makeText(this,"Сервер пока недоступен: "+error,Toast.LENGTH_LONG).show(); else showAuthScreen("Вход"); });
        });
        root.addView(save);
    }

    private void initApi() {
        try { api=new ApiClient(serverUrl); } catch(Exception e) { api=null; }
    }

    private void connectRealtime() {
        if (api==null || accessToken==null || accessToken.isEmpty()) return;
        api.connect(accessToken,new ApiClient.ConnectionListener() {
            public void onState(String state) { connectionState=state; }
            public void onMessage(JSONObject message) { Toast.makeText(MainActivity.this,"Новое сообщение получено",Toast.LENGTH_SHORT).show(); }
        });
    }

    private void authenticated(JSONObject data) {
        String token=data.optString("token","");
        if(token.isEmpty()) { Toast.makeText(this,"Сервер не вернул токен",Toast.LENGTH_LONG).show(); return; }
        try { sessionStore.saveToken(token); accessToken=token; initApi(); connectRealtime(); showScreen("Чаты"); }
        catch(Exception e) { Toast.makeText(this,"Не удалось сохранить сессию",Toast.LENGTH_LONG).show(); }
    }

    private void showAuthScreen(String initialMode) {
        final String[] mode={initialMode};
        root=vertical(); root.setBackgroundColor(Color.WHITE); setContentView(root);
        TextView title=label("GGgram",30,accent); title.setTypeface(null,Typeface.BOLD); title.setGravity(Gravity.CENTER); pad(title,16,30,16,8); root.addView(title);
        TextView subtitle=label("Собственный мессенджер",14,Color.GRAY); subtitle.setGravity(Gravity.CENTER); root.addView(subtitle);
        LinearLayout tabs=horizontal(); Button login=actionButton("Вход",() -> showAuthScreen("Вход")); Button register=actionButton("Регистрация",() -> showAuthScreen("Регистрация")); tabs.addView(login,new LinearLayout.LayoutParams(0,dp(52),1)); tabs.addView(register,new LinearLayout.LayoutParams(0,dp(52),1)); root.addView(tabs);
        EditText email=new EditText(this); email.setSingleLine(true); email.setHint("Email"); email.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS); pad(email,18,6,18,6); root.addView(email);
        EditText username=new EditText(this); username.setSingleLine(true); username.setHint("Username (например, android_pro)"); pad(username,18,6,18,6);
        if(mode[0].equals("Регистрация")) root.addView(username);
        EditText password=new EditText(this); password.setSingleLine(true); password.setHint("Пароль (минимум 10 символов)"); password.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD); pad(password,18,6,18,6); root.addView(password);
        EditText code=new EditText(this); code.setSingleLine(true); code.setHint("Код из письма"); code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); pad(code,18,6,18,6);
        if(mode[0].equals("Подтверждение")) root.addView(code);
        Button submit=actionButton(mode[0].equals("Вход")?"Войти":mode[0].equals("Регистрация")?"Создать аккаунт":"Подтвердить email",() -> {
            if(api==null) { showServerSetup(); return; }
            String mail=email.getText().toString().trim().toLowerCase(Locale.ROOT);
            String pass=password.getText().toString();
            try {
                JSONObject payload=new JSONObject(); payload.put("email",mode[0].equals("Подтверждение")?pendingEmail:mail);
                if(mode[0].equals("Вход")) {
                    payload.put("password",pass);
                    api.request("/auth/login",payload,(data,error)->{if(error!=null) Toast.makeText(this,error,Toast.LENGTH_LONG).show(); else authenticated(data);});
                } else if(mode[0].equals("Регистрация")) {
                    payload.put("username",username.getText().toString().trim()); payload.put("password",pass);
                    api.request("/auth/register",payload,(data,error)->{if(error!=null) Toast.makeText(this,error,Toast.LENGTH_LONG).show(); else {pendingEmail=mail; showAuthScreen("Подтверждение"); Toast.makeText(this,"Код отправлен на "+mail,Toast.LENGTH_LONG).show();}});
                } else {
                    payload.put("code",code.getText().toString().trim());
                    api.request("/auth/verify-email",payload,(data,error)->{if(error!=null) Toast.makeText(this,error,Toast.LENGTH_LONG).show(); else authenticated(data);});
                }
            } catch(Exception e) { Toast.makeText(this,"Проверь введённые данные",Toast.LENGTH_LONG).show(); }
        });
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(54)); sp.setMargins(dp(18),dp(18),dp(18),dp(8)); root.addView(submit,sp);
        TextView change=label("Адрес сервера: "+serverUrl+"  ·  изменить",12,Color.GRAY); pad(change,18,18,18,18); root.addView(change); change.setOnClickListener(v->{ sessionStore.clear(); accessToken=null; showServerSetup(); });
    }

    private void seedChats() {
        chats.add(new Chat("Избранное", "Сохранённые сообщения", "10:42", "⭐", 0));
        chats.add(new Chat("GGgram News", "Новые возможности уже в разработке", "09:18", "G", 2));
        chats.add(new Chat("Алексей", "Окей, договорились", "Вчера", "А", 0));
        chats.add(new Chat("Дизайн и идеи", "Кто видел новый макет?", "Вчера", "🎨", 5));
        chats.add(new Chat("Мария", "Фото", "Пн", "М", 0));
        chats.add(new Chat("Разработчики", "Сборка тестовой версии готова", "Вс", "💻", 0));
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private TextView label(String value, int size, int color) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL); return t;
    }
    private TextView heading(String value) {
        TextView t=label(value,22,Color.WHITE); t.setTypeface(null,Typeface.BOLD); return t;
    }
    private LinearLayout vertical() {
        LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private LinearLayout horizontal() {
        LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private void pad(View v,int l,int t,int r,int b) { v.setPadding(dp(l),dp(t),dp(r),dp(b)); }
    private Button actionButton(String text, Runnable run) {
        Button b=new Button(this); b.setText(text); b.setAllCaps(false);
        b.setOnClickListener(v -> run.run()); return b;
    }

    private void showScreen(String screen) {
        currentScreen=screen;
        root=vertical(); root.setBackgroundColor(Color.WHITE);
        setContentView(root);
        if (screen.equals("Авторизация")) showAuthScreen("Вход");
        else if (screen.equals("Чаты")) showChats();
        else if (screen.equals("Контакты")) showContacts();
        else if (screen.equals("Звонки")) showCalls();
        else if (screen.equals("Настройки")) showSettings();
        else if (screen.equals("Профиль")) showProfile();
        else if (screen.equals("Telegram Premium")) showPremium();
        else if (screen.equals("Избранное")) showSaved();
        else if (screen.equals("Стикеры")) showStickerEditor();
        else if (screen.startsWith("chat:")) showChat(screen.substring(5));
        else showChats();
    }

    private void topBar(String title, boolean back, String right, Runnable rightAction) {
        LinearLayout bar=horizontal(); bar.setBackgroundColor(accent); pad(bar,16,8,12,8);
        if(back) { TextView b=label("‹",34,Color.WHITE); b.setGravity(Gravity.CENTER); bar.addView(b,new LinearLayout.LayoutParams(dp(42),dp(48))); b.setOnClickListener(v -> showScreen("Чаты")); }
        TextView name=heading(title); bar.addView(name,new LinearLayout.LayoutParams(0,dp(48),1));
        if(right!=null) { TextView r=label(right,23,Color.WHITE); r.setGravity(Gravity.CENTER); bar.addView(r,new LinearLayout.LayoutParams(dp(42),dp(48))); r.setOnClickListener(v -> {if(rightAction!=null) rightAction.run();}); }
        root.addView(bar);
    }

    private void sectionTitle(String s) {
        TextView t=label(s,13,Color.rgb(120,130,140)); pad(t,18,16,12,6); root.addView(t);
    }

    private void showChats() {
        topBar("GGgram",false,"⌕",() -> showSearch());
        TextView status=label("● "+connectionState,11,Color.GRAY); pad(status,16,2,12,2); root.addView(status);
        EditText search=new EditText(this); search.setSingleLine(true); search.setTextSize(15);
        search.setHint("Поиск"); pad(search,16,0,16,0); root.addView(search);
        LinearLayout list=vertical(); root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        Runnable render=() -> {
            list.removeAllViews();
            String q=search.getText().toString().toLowerCase(Locale.ROOT);
            for(Chat c:chats) if(c.name.toLowerCase(Locale.ROOT).contains(q) || c.message.toLowerCase(Locale.ROOT).contains(q)) addChatRow(list,c);
        };
        render.run();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int st,int count,int after) {}
            public void onTextChanged(CharSequence s,int st,int before,int count) { render.run(); }
            public void afterTextChanged(Editable e) {}
        });
        TextView compose=label("✎",25,Color.WHITE); compose.setGravity(Gravity.CENTER); compose.setBackground(shape(accent,40));
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(dp(56),dp(56)); fp.gravity=Gravity.RIGHT; fp.setMargins(0,0,dp(20),dp(12));
        root.addView(compose,fp); compose.setOnClickListener(v -> showScreen("Контакты"));
        bottomNav();
    }

    private void addChatRow(LinearLayout list, Chat c) {
        LinearLayout row=horizontal(); pad(row,14,9,14,9);
        TextView avatar=label(c.emoji,23,Color.WHITE); avatar.setGravity(Gravity.CENTER); avatar.setBackground(shape(accent,40));
        row.addView(avatar,new LinearLayout.LayoutParams(dp(52),dp(52)));
        LinearLayout info=vertical(); pad(info,12,0,0,0);
        LinearLayout first=horizontal();
        TextView n=label(c.name,16,Color.rgb(30,40,50)); n.setTypeface(null,Typeface.BOLD);
        first.addView(n,new LinearLayout.LayoutParams(0,dp(25),1));
        first.addView(label(c.time,11,Color.GRAY));
        info.addView(first);
        LinearLayout second=horizontal();
        TextView m=label(c.message,13,Color.GRAY); second.addView(m,new LinearLayout.LayoutParams(0,dp(23),1));
        if(c.unread>0) { TextView badge=label(String.valueOf(c.unread),11,Color.WHITE); badge.setGravity(Gravity.CENTER); badge.setBackground(shape(accent,30)); second.addView(badge,new LinearLayout.LayoutParams(dp(22),dp(22))); }
        info.addView(second);
        row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        list.addView(row); View line=new View(this); line.setBackgroundColor(0xffeeeeee);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1)); lp.setMargins(dp(78),0,0,0); list.addView(line,lp);
        row.setOnClickListener(v -> showScreen("chat:"+c.name));
    }

    private void bottomNav() {
        LinearLayout nav=horizontal(); nav.setBackgroundColor(0xfffafafa);
        String[] names={"Чаты","Контакты","Звонки","Настройки"};
        String[] icons={"▤","♙","☎","⚙"};
        for(int i=0;i<names.length;i++) {
            final String s=names[i]; LinearLayout item=vertical(); item.setGravity(Gravity.CENTER);
            TextView ic=label(icons[i],20,s.equals(currentScreen)?accent:Color.GRAY); ic.setGravity(Gravity.CENTER);
            TextView tx=label(s,10,s.equals(currentScreen)?accent:Color.GRAY); tx.setGravity(Gravity.CENTER);
            item.addView(ic); item.addView(tx); nav.addView(item,new LinearLayout.LayoutParams(0,dp(54),1));
            item.setOnClickListener(v -> showScreen(s));
        }
        root.addView(nav);
    }

    private void showContacts() {
        topBar("Контакты",false,"＋",() -> Toast.makeText(this,"Контакты устройства доступны после отдельного разрешения",Toast.LENGTH_SHORT).show());
        sectionTitle("ДЕМО-КОНТАКТЫ");
        for(String s:new String[]{"Алексей","Мария","GGgram News","Разработчики"}) {
            TextView t=label("   ●     "+s,16,Color.DKGRAY); pad(t,12,12,12,12); root.addView(t);
            t.setOnClickListener(v -> showScreen("chat:"+s));
        }
        root.addView(new View(this),new LinearLayout.LayoutParams(1,0,1)); bottomNav();
    }

    private void showCalls() {
        topBar("Звонки",false,"＋",() -> Toast.makeText(this,"Для реальных звонков нужно подключение Telegram",Toast.LENGTH_LONG).show());
        sectionTitle("НЕДАВНИЕ");
        TextView t=label("   ☎     Здесь будут недавние звонки",15,Color.DKGRAY); pad(t,12,18,12,18); root.addView(t);
        root.addView(new View(this),new LinearLayout.LayoutParams(1,0,1)); bottomNav();
    }

    private void showChat(String name) {
        topBar(name,true,"⋮",() -> Toast.makeText(this,"Действия чата",Toast.LENGTH_SHORT).show());
        LinearLayout messages=vertical(); messages.setPadding(dp(12),dp(12),dp(12),dp(12));
        TextView note=label("Это демонстрационный чат GGgram. Сообщения сохраняются только в этом экране.",13,Color.GRAY);
        messages.addView(note);
        TextView sample=label("Привет! Это интерфейс чата в стиле Telegram.",15,Color.DKGRAY);
        pad(sample,12,10,12,10); sample.setBackground(shape(0xfff0f2f5,16)); messages.addView(sample);
        ScrollView scroll=new ScrollView(this); scroll.addView(messages); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout composer=horizontal(); pad(composer,8,5,8,5);
        EditText input=new EditText(this); input.setSingleLine(true); input.setHint("Сообщение");
        composer.addView(input,new LinearLayout.LayoutParams(0,dp(48),1));
        TextView send=label("➤",22,accent); pad(send,12,8,12,8); composer.addView(send);
        send.setOnClickListener(v -> {String value=input.getText().toString().trim(); if(!value.isEmpty()){TextView msg=label(value,15,Color.DKGRAY); pad(msg,12,10,12,10); msg.setBackground(shape(0xffd9fdd3,16)); LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2); p.gravity=Gravity.RIGHT; p.topMargin=dp(8); messages.addView(msg,p); input.setText(""); scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));}});
        root.addView(composer);
    }

    private void showSearch() {
        showScreen("Чаты");
    }

    private void showSaved() {
        topBar("Избранное",true,null,null);
        sectionTitle("СОХРАНЁННОЕ");
        for(String s:saved) { TextView t=label("⭐  "+s,15,Color.DKGRAY); pad(t,16,10,16,10); root.addView(t); }
        root.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));
    }

    private void showProfile() {
        topBar("Профиль",true,"✎",() -> Toast.makeText(this,"Редактирование профиля — локальный макет",Toast.LENGTH_SHORT).show());
        TextView avatar=label("G",34,Color.WHITE); avatar.setGravity(Gravity.CENTER); avatar.setBackground(shape(accent,60));
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(dp(92),dp(92)); ap.gravity=Gravity.CENTER; ap.topMargin=dp(28); root.addView(avatar,ap);
        TextView name=label("Пользователь GGgram",20,Color.BLACK); name.setGravity(Gravity.CENTER); root.addView(name);
        TextView phone=label(prefs.getBoolean("hide_phone",false)?"Номер скрыт локально":"+7 900 000-00-00",14,Color.GRAY); phone.setGravity(Gravity.CENTER); root.addView(phone);
        TextView username=label(prefs.getBoolean("hide_username",false)?"Имя пользователя скрыто":"@gggram_user",14,Color.GRAY); username.setGravity(Gravity.CENTER); root.addView(username);
        root.addView(actionButton("Настройки профиля",() -> showScreen("Настройки")));
    }

    private void rowSetting(String title,String subtitle,boolean checked,String key) {
        LinearLayout row=horizontal(); pad(row,16,9,16,9);
        LinearLayout texts=vertical(); texts.addView(label(title,15,Color.DKGRAY)); if(subtitle!=null) texts.addView(label(subtitle,12,Color.GRAY));
        row.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
        Switch sw=new Switch(this); sw.setChecked(prefs.getBoolean(key,checked)); row.addView(sw);
        sw.setOnCheckedChangeListener((b,on) -> prefs.edit().putBoolean(key,on).apply());
        root.addView(row);
    }

    private void showSettings() {
        topBar("Настройки",false,null,null);
        sectionTitle("АККАУНТ");
        TextView profile=label("   ●   Пользователь GGgram     ›",16,Color.DKGRAY); pad(profile,12,14,12,14); root.addView(profile); profile.setOnClickListener(v -> showScreen("Профиль"));
        TextView premium=label("   ✦   Telegram Premium     ›",16,0xff8b5cf6); pad(premium,12,14,12,14); root.addView(premium); premium.setOnClickListener(v -> showScreen("Telegram Premium"));
        sectionTitle("GGGRAM");
        rowSetting("Скрывать номер в интерфейсе","Только локальное отображение",false,"hide_phone");
        rowSetting("Скрывать username в интерфейсе","Не меняет настройки аккаунта Telegram",false,"hide_username");
        rowSetting("Быстрый режим загрузок","Демонстрационный переключатель",false,"fast_download");
        TextView color=label("   Цвет интерфейса (HEX)     "+prefs.getString("accent","#3390EC"),15,Color.DKGRAY); pad(color,12,14,12,14); root.addView(color);
        color.setOnClickListener(v -> showColorDialog());
        TextView fonts=label("   Шрифт интерфейса     ›",15,Color.DKGRAY); pad(fonts,12,14,12,14); root.addView(fonts); fonts.setOnClickListener(v -> showFontDialog());
        TextView stickers=label("   Редактор стикеров     ›",15,Color.DKGRAY); pad(stickers,12,14,12,14); root.addView(stickers); stickers.setOnClickListener(v -> showScreen("Стикеры"));
        TextView savedLink=label("   Избранное / Saved Messages     ›",15,Color.DKGRAY); pad(savedLink,12,14,12,14); root.addView(savedLink); savedLink.setOnClickListener(v -> showScreen("Избранное"));
        root.addView(new View(this),new LinearLayout.LayoutParams(1,0,1)); bottomNav();
    }

    private void showPremium() {
        root.setBackgroundColor(0xff111827);
        LinearLayout bar=horizontal(); pad(bar,16,8,16,8);
        TextView back=label("‹",34,Color.WHITE); bar.addView(back); back.setOnClickListener(v -> showScreen("Настройки"));
        TextView title=heading("Telegram Premium"); pad(title,12,0,0,0); bar.addView(title); root.addView(bar);
        TextView star=label("✦",58,0xffd7b5ff); star.setGravity(Gravity.CENTER); star.setBackground(shape(0xff433078,60));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(112),dp(112)); sp.gravity=Gravity.CENTER; sp.topMargin=dp(28); root.addView(star,sp);
        TextView hero=label("Telegram Premium",25,Color.WHITE); hero.setGravity(Gravity.CENTER); hero.setTypeface(null,Typeface.BOLD); pad(hero,8,18,8,4); root.addView(hero);
        TextView desc=label("Больше возможностей и особый стиль общения",14,0xffcbd5e1); desc.setGravity(Gravity.CENTER); root.addView(desc);
        String[] features={"Значок Premium рядом с именем","Эксклюзивные реакции и стикеры","Дополнительные настройки оформления","Анимированные аватары и эффекты","Расширенные возможности интерфейса"};
        for(String f:features) { TextView t=label("✦   "+f,15,Color.WHITE); pad(t,22,12,16,12); root.addView(t); }
        TextView status=label(prefs.getBoolean("visual_premium",false)?"Визуальный режим включён":"Демонстрационный экран — без подписки",13,0xffc4b5fd); status.setGravity(Gravity.CENTER); pad(status,8,12,8,8); root.addView(status);
        Button toggle=actionButton(prefs.getBoolean("visual_premium",false)?"Выключить визуальный Premium":"Включить визуальный Premium",() -> {
            boolean on=!prefs.getBoolean("visual_premium",false); prefs.edit().putBoolean("visual_premium",on).apply(); showScreen("Telegram Premium");
        });
        toggle.setTextColor(Color.WHITE); toggle.setBackground(shape(0xff8b5cf6,28)); LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(52)); bp.setMargins(dp(22),dp(14),dp(22),dp(10)); root.addView(toggle,bp);
        TextView disclaimer=label("Это только оформление GGgram. Настоящий Telegram Premium не активируется и серверные функции не разблокируются.",12,0xff9ca3af); disclaimer.setGravity(Gravity.CENTER); pad(disclaimer,24,8,24,18); root.addView(disclaimer);
    }

    private void showColorDialog() {
        EditText input=new EditText(this); input.setSingleLine(true); input.setHint("#3390EC");
        new android.app.AlertDialog.Builder(this).setTitle("Цвет интерфейса HEX").setView(input)
            .setPositiveButton("Применить",(d,w) -> {try {String c=input.getText().toString().trim(); if(!c.startsWith("#")) c="#"+c; accent=Color.parseColor(c); prefs.edit().putString("accent",c).apply(); showScreen("Настройки");} catch(Exception e){Toast.makeText(this,"Неверный HEX",Toast.LENGTH_SHORT).show();}})
            .setNegativeButton("Отмена",null).show();
    }

    private void showFontDialog() {
        String[] fonts={"Обычный","С засечками","Моноширинный","Рукописный"};
        new android.app.AlertDialog.Builder(this).setTitle("Шрифт").setItems(fonts,(d,which) -> {prefs.edit().putInt("font",which).apply(); Toast.makeText(this,"Выбор сохранён для следующего этапа оформления",Toast.LENGTH_SHORT).show();}).show();
    }

    private void showStickerEditor() {
        topBar("Редактор стикеров",true,null,null);
        TextView preview=label("🙂",72,Color.DKGRAY); preview.setGravity(Gravity.CENTER); root.addView(preview,new LinearLayout.LayoutParams(-1,dp(180)));
        EditText caption=new EditText(this); caption.setHint("Подпись к стикеру"); pad(caption,16,4,16,4); root.addView(caption);
        root.addView(actionButton("Предпросмотр",() -> Toast.makeText(this,"Это макет редактора. Экспорт стикеров появится после реализации.",Toast.LENGTH_LONG).show()));
        root.addView(label("Здесь будет редактор собственных стикеров без ботов. Пока доступен только интерфейс.",13,Color.GRAY));
    }

    @Override protected void onResume() { super.onResume(); if (accessToken!=null) { if(api==null) initApi(); connectRealtime(); } }
    @Override protected void onPause() { if(api!=null) api.close(); super.onPause(); }
    @Override public void onBackPressed() {
        if(currentScreen.startsWith("chat:") || currentScreen.equals("Профиль") || currentScreen.equals("Telegram Premium") || currentScreen.equals("Избранное") || currentScreen.equals("Стикеры")) showScreen("Чаты");
        else super.onBackPressed();
    }
}
