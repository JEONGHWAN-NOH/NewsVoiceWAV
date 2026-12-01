package com.newsvoice.tts;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.SharedPreferences;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.work.WorkManager;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * NewsVoice: offline device-engine Korean TTS sample.
 * Voice gender is not exposed by Android TTS API; user must verify chosen voice.
 * synthesizeToFile format depends on the TTS engine: this app verifies RIFF/WAVE.
 */
public final class MainActivity extends Activity implements TextToSpeech.OnInitListener {
    private static final int DARK = 0xff0e2942;
    private static final int OPENING_PICKER=5110;


    private static final int SCRIPT_PICKER=5111;
    private final java.util.concurrent.ExecutorService packTasks=java.util.concurrent.Executors.newSingleThreadExecutor();





    private TextView openingAStatus;
    private android.media.MediaPlayer openingPreview;
    private static final int MINT = 0xff157e71;
    private TextToSpeech tts;
    private boolean ready = false;
    private EditText editor;
    private Spinner voicesSpinner, presetsSpinner;
    private TextView status, jobStatus, etaText, speedValue, pitchValue;
    private android.widget.ProgressBar renderProgress;
    private SharedPreferences.OnSharedPreferenceChangeListener jobListener;
    private SeekBar speedBar, pitchBar;
    private final List<Voice> koreanVoices = new ArrayList<>();
    private static final String[] PRESET_NAMES = {"표준형 뉴스 앵커", "차분형 뉴스 앵커", "명료형 뉴스 앵커", "부드러운형 뉴스 앵커", "직접 조절"};
    private static final float[] PRESET_RATES = {0.95f, 0.90f, 1.00f, 0.90f};
    private static final float[] PRESET_PITCHES = {1.00f, 0.95f, 1.05f, 1.05f};
    private String currentEngine = "";
    private int selectedPreset = 0;
    private CheckBox videoCheck;
    private static final int BATCH_PICKER=5460;
    private TextView homeStatus;
    private Runnable returnToMain;
    private boolean inWizard;
    @Override public void onBackPressed(){
        if(inWizard&&returnToMain!=null){returnToMain.run();return;}
        new android.app.AlertDialog.Builder(this).setMessage("앱을 종료하시겠습니까?")
            .setNegativeButton("취소",null).setPositiveButton("종료",(d,w)->finish()).show();
    }
    private static final int PHOTO_PICKER=5440;
    private final ImageView[] thumbnails=new ImageView[11];
    private TextView photoStatus;
    private ImageView coverPreview;
    private final Runnable refreshPhotos=this::refreshPhotos;
    private int refreshGeneration;
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putString("workingScript",editor.getText().toString());
    }
    private void addPhotoSlot(LinearLayout body,int slot,String label){
        LinearLayout row=new LinearLayout(this);
        body.addView(row,lp(-1,64,4));
        ImageView photo=new ImageView(this);
        thumbnails[slot]=photo;
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photo.setBackgroundColor(0xffeff4f6);
        row.addView(photo,lp(70,64,0));
        Button choose=btn(slot==NewsImagePack.COVER_SLOT?"기본 표지 변경 · 갤러리":label+" 사진 선택",0xffe3eff2,DARK);
        row.addView(choose,new LinearLayout.LayoutParams(0,-1,1));
        choose.setOnClickListener(v->pickPhoto(slot));
    }
    private void pickPhoto(int slot){
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*");
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(pick,PHOTO_PICKER+slot);
    }
    private void resetCover(){
        packTasks.execute(()->{
            try{NewsImagePack.resetCover(this);runOnUiThread(()->{schedulePhotos();updateStatus("기본 표지 복원 완료");});}
            catch(IOException e){runOnUiThread(()->updateStatus("표지 복원 실패: "+e.getMessage()));}
        });
    }
    private void schedulePhotos(){
        if(isDestroyed()||packTasks.isShutdown())return;
        refreshGeneration++;
        main.removeCallbacks(refreshPhotos);
        main.postDelayed(refreshPhotos,200);
    }
    private void refreshPhotos(){
        final int generation=refreshGeneration;
        String script=editor.getText().toString();
        packTasks.execute(()->{
            boolean matches=false;int newsCount=0;
            try{List<NewsStory> stories=NewsBroadcastSegments.build(script,"");matches=NewsImagePack.matches(this,stories);newsCount=NewsBroadcastSegments.newsCount(stories);}catch(IllegalArgumentException ignored){}
            android.graphics.Bitmap[] images=new android.graphics.Bitmap[thumbnails.length];
            for(int i=0;i<images.length;i++){
                images[i]=NewsImagePack.load(this,i);
            }
            final int articles=newsCount, photos=NewsImagePack.count(this);final boolean matched=matches;
            android.graphics.Bitmap frame=NewsCardPainter.renderCover(this,articles,NewsCoverMeta.now(),images[NewsImagePack.COVER_SLOT]);
            final android.graphics.Bitmap preview=android.graphics.Bitmap.createScaledBitmap(frame,360,640,true);
            if(frame!=preview)frame.recycle();
            runOnUiThread(()->{
                if(isDestroyed()||generation!=refreshGeneration){for(android.graphics.Bitmap b:images)if(b!=null)b.recycle();preview.recycle();return;}
                for(int i=0;i<images.length;i++)thumbnails[i].setImageBitmap(images[i]);
                if(coverPreview!=null)coverPreview.setImageBitmap(preview);else preview.recycle();
                if(photoStatus!=null)photoStatus.setText("인식된 뉴스: "+articles+"건 · 사진 등록: "+photos+"/8장"+(photos>0&&!matched?" · 대본 변경: 제작 전 순서 확인":""));
            });
        });
    }
    private long taskToken = 0;
    private int lastQueuedIndex = -1;
    private List<String> playbackSegments = new ArrayList<>();
    private int playbackIndex = -1;
    private long playbackToken = -1;
    private final Handler main = new Handler(Looper.getMainLooper());

    private static int dp(Activity a, int d) { return Math.round(d*a.getResources().getDisplayMetrics().density); }
    private LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w < 0 ? w : dp(this,w), h < 0 ? h : dp(this,h));
        p.topMargin = dp(this,top); return p;
    }
    private TextView text(String s, int size, boolean bold) {
        TextView t = new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(DARK);
        if(bold)t.setTypeface(null,Typeface.BOLD);return t;
    }
    private static GradientDrawable rounded(int color, int r) {
        GradientDrawable d = new GradientDrawable();d.setColor(color);d.setCornerRadius(r);return d;
    }
    private Button btn(String label, int bg, int foreground) {
        Button b = new Button(this); b.setAllCaps(false);b.setText(label);b.setTextSize(14);
        b.setTextColor(foreground);b.setBackground(rounded(bg,dp(this,13)));return b;
    }
    private void refreshRenderProgress(){
        android.content.SharedPreferences p=AppPrefs.get(this);
        int percent=p.getInt("render_percent",0);
        boolean active=p.getBoolean("render_active",false);
        String stage=p.getString("render_stage",p.getString("status","작업 기록 없음"));
        if(renderProgress!=null)renderProgress.setProgress(percent);
        if(jobStatus!=null)jobStatus.setText((active?"영상 제작 진행 중: ":"제작 상태: ")+stage);
        if(etaText!=null){
            long ms=p.getLong("render_eta_ms",-1);
            String remaining=active?(ms<0?"남은 시간 계산 중":
                String.format(Locale.KOREA,"예상 남은 시간: 약 %02d분 %02d초",ms/60000,(ms/1000)%60)):
                (percent==100?"제작 완료 · 100%":"대기 중");
            etaText.setText("제작 진행률 "+percent+"%    |    "+remaining);
        }
    }
    private void updateStatus(String message) { main.post(() -> { if(status != null) status.setText(message); if(homeStatus!=null)homeStatus.setText(message); }); }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppPrefs.disableAuto(this);
        WorkManager.getInstance(this).cancelUniqueWork(NewsVoiceWorker.UNIQUE_SYNC);
        WorkManager.getInstance(this).cancelUniqueWork("newsvoice_now");
        getWindow().setStatusBarColor(0xfff7fbff);getWindow().setNavigationBarColor(0xfff7fbff);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView sc = new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(0xfff7fbff);
        LinearLayout body = new LinearLayout(this);body.setPadding(dp(this,20),dp(this,27),dp(this,20),dp(this,30));body.setOrientation(LinearLayout.VERTICAL);sc.addView(body);
        TextView brand=text("●  "+getString(R.string.app_display_name),19,true);brand.setTextColor(MINT);body.addView(brand);
        TextView headline=text("오늘의 종합뉴스",24,true);body.addView(headline,lp(-1,-2,14));
        TextView sub=text("원고를 입력하고 한국어 음성을 선택해 낭독하세요.",13,false);sub.setTextColor(0xff61778e);body.addView(sub,lp(-1,-2,5));
        TextView voiceHeader=text("01  음성 등록 · TTS 설정",17,true);body.addView(voiceHeader,lp(-1,-2,25));
        body.addView(text("Google TTS · 한국어 음성 (Google 음성 서비스 설치 필요)",13,false),lp(-1,-2,6));
        Button installTts=btn("Google 음성 서비스 설치/업데이트",0xffe3eff2,DARK);
        body.addView(installTts,lp(-1,48,8));
        installTts.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("market://details?id=com.google.android.tts")));}catch(Exception e){startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.tts")));}});
        voicesSpinner = new Spinner(this); voicesSpinner.setBackground(rounded(0xffe7f1f6,dp(this,12)));
        body.addView(voicesSpinner,lp(-1,52,10));
        body.addView(text("아나운서 낭독 스타일",14,true),lp(-1,-2,14));
        presetsSpinner = new Spinner(this);presetsSpinner.setBackground(rounded(0xffe7f1f6,dp(this,12)));
        body.addView(presetsSpinner,lp(-1,52,8));
        TextView presetNote=text("스타일 4종은 같은 목소리의 속도·음높이를 조정합니다. 서로 다른 성우 4명이 아닙니다.",12,false);
        presetNote.setTextColor(0xff61778e);body.addView(presetNote,lp(-1,-2,5));
        android.content.SharedPreferences voicePrefs=AppPrefs.get(this);
        selectedPreset=Math.max(0,Math.min(PRESET_NAMES.length-1,voicePrefs.getInt("preset",4)));
        ArrayAdapter<String> presetAdapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,PRESET_NAMES);
        presetsSpinner.setAdapter(presetAdapter);
        presetsSpinner.setSelection(selectedPreset);
        speedValue=text("낭독 속도",14,true);body.addView(speedValue,lp(-1,-2,16));
        speedBar = new SeekBar(this);speedBar.setMax(13);
        speedBar.setProgress(Math.max(0,Math.min(13,Math.round((AppPrefs.speed(this)-0.65f)/0.05f))));
        body.addView(speedBar,lp(-1,-2,2));
        pitchValue=text("음높이",14,true);body.addView(pitchValue,lp(-1,-2,10));
        pitchBar = new SeekBar(this);pitchBar.setMax(8);
        pitchBar.setProgress(Math.max(0,Math.min(8,Math.round((AppPrefs.pitch(this)-0.80f)/0.05f))));
        body.addView(pitchBar,lp(-1,-2,2));
        SeekBar.OnSeekBarChangeListener change=new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar s,int progress,boolean user){
                speedValue.setText(String.format(Locale.KOREA,"낭독 속도 %.2f×",rate()));
                pitchValue.setText(String.format(Locale.KOREA,"음높이 %.2f",pitch()));
                if(user){
                    selectedPreset=4;
                    presetsSpinner.setSelection(4);
                    if(ready)persistVoiceSettings();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s){}
            @Override public void onStopTrackingTouch(SeekBar s){}
        };
        speedBar.setOnSeekBarChangeListener(change);pitchBar.setOnSeekBarChangeListener(change);
        speedValue.setText(String.format(Locale.KOREA,"낭독 속도 %.2f×",rate()));
        pitchValue.setText(String.format(Locale.KOREA,"음높이 %.2f",pitch()));
        presetsSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,View view,int position,long id){
                if(position!=selectedPreset){
                    selectedPreset=position;
                    if(position>=0 && position<4){
                        speedBar.setProgress(Math.round((PRESET_RATES[position]-0.65f)/0.05f));
                        pitchBar.setProgress(Math.round((PRESET_PITCHES[position]-0.80f)/0.05f));
                    }
                    if(ready)persistVoiceSettings();
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent){}
        });
        TextView scriptHeader=text("방송 자료 등록 · 대본",20,true);body.addView(scriptHeader,lp(-1,-2,21));
        editor = new EditText(this);editor.setTextSize(16);editor.setTextColor(DARK);editor.setGravity(Gravity.TOP);editor.setPadding(dp(this,14),dp(this,14),dp(this,14),dp(this,14));
        editor.setHint("아나운서 대본 전체를 붙여 넣으세요. 첫 번째 소식입니다. 등 순서가 있으면 자동으로 뉴스를 분리합니다.");editor.setMinLines(8);editor.setBackgroundResource(R.drawable.bg_editor);
        editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        LinearLayout scriptActions=new LinearLayout(this);
        body.addView(scriptActions,lp(-1,52,8));
        Button importScript=btn("대본 불러오기",0xffe3eff2,DARK);
        Button clearScript=btn("대본 지우기",0xffffeeee,0xff90252b);
        scriptActions.addView(importScript,new LinearLayout.LayoutParams(0,-1,1));
        scriptActions.addView(clearScript,new LinearLayout.LayoutParams(0,-1,1));
        body.addView(editor,lp(-1,-2,10));
        Button undo=btn("되돌리기",0xffe7f2f3,MINT);
        body.addView(undo,lp(-1,48,4));
        undo.setVisibility(View.GONE);
        editor.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                undo.setTag(null);
                undo.setVisibility(View.GONE);
            }
            public void afterTextChanged(android.text.Editable s){schedulePhotos();}
        });
        clearScript.setOnClickListener(v->{
            String previous=editor.getText().toString();
            if(previous.isEmpty())return;
            taskToken++; playbackIndex=-1; playbackToken=-1; playbackSegments.clear();
            if(tts!=null)tts.stop();
            editor.setText("");
            undo.setTag(previous);
            undo.setVisibility(View.VISIBLE);
            updateStatus("대본을 지웠습니다.");
        });
        undo.setOnClickListener(v->{
            String previous=(String)undo.getTag();
            if(previous!=null){editor.setText(previous);editor.setSelection(editor.length());}
        });
        importScript.setOnClickListener(v->{
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.setType("text/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(pick,SCRIPT_PICKER);
        });
        TextView photoHeader=text("기사별 AI 이미지 · 대본과 함께 등록",16,true);body.addView(photoHeader,lp(-1,-2,14));
        Button clearPack=btn("등록 이미지 제거",0xffe3eff2,DARK);body.addView(clearPack,lp(-1,48,5));
        clearPack.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setMessage("등록한 기사 이미지를 제거할까요? 대본은 유지됩니다.")
            .setNegativeButton("취소",null).setPositiveButton("제거",(d,w)->{packTasks.execute(()->{NewsImagePack.remove(this);runOnUiThread(this::schedulePhotos);});updateStatus("이미지 제거 완료");}).show());
        body.addView(text("대본을 변경하면 이미지 연결을 다시 확인합니다. 일치하지 않거나 이미지가 없으면 본문만 표시합니다.",12,false),lp(-1,-2,5));
        body.addView(text("방송 표지 이미지 · 첫 4초",16,true),lp(-1,-2,14));
        addPhotoSlot(body,NewsImagePack.COVER_SLOT,"표지 이미지");
        Button resetCover=btn("기본 표지로 복원",0xffe3eff2,DARK);
        body.addView(resetCover,lp(-1,48,5));
        resetCover.setOnClickListener(v->resetCover());
        body.addView(text("선택한 표지는 다음 방송에도 유지됩니다. 원본 비율을 유지하며 전체 이미지가 보입니다.",12,false),lp(-1,-2,5));
        body.addView(text("아나운서 사진",16,true),lp(-1,-2,14));
        addPhotoSlot(body,NewsImagePack.OPENING_SLOT,"시작 인사");
        addPhotoSlot(body,NewsImagePack.CLOSING_SLOT,"마감 인사");
        body.addView(text("뉴스별 사진 등록·교체",16,true),lp(-1,-2,14));
        photoStatus=text("인식된 뉴스: 0건 · 사진 등록: 0/8장",14,true);body.addView(photoStatus,lp(-1,-2,6));
        Button batch=btn("뉴스 사진 8장 일괄 등록",MINT,Color.WHITE);body.addView(batch,lp(-1,52,8));
        batch.setOnClickListener(v->{Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*");pick.addCategory(Intent.CATEGORY_OPENABLE);pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(pick,BATCH_PICKER);});
        body.addView(text("8개 사진은 대본과 독립적으로 등록됩니다. 대본 수정 후에도 삭제되지 않습니다. 제작 전에 뉴스 수와 등록 사진을 확인하세요.",13,false),lp(-1,-2,5));
        for(int i=1;i<=8;i++)addPhotoSlot(body,i,i+"번 뉴스");
        editor.setText(savedInstanceState!=null?savedInstanceState.getString("workingScript",""):AppPrefs.get(this).getString("working_script",""));
        editor.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){AppPrefs.get(MainActivity.this).edit().putString("working_script",s.toString()).apply();}
        });
        schedulePhotos();
        TextView note=text("A안: 아나운서 대본만 붙여 넣으면 '첫 번째 뉴스입니다.' 같은 순서를 분석해 뉴스별로 자동 분리합니다. 기존 '제목 + 본문 + ===' 형식도 유지됩니다. 기사별 이미지와 큰 본문이 음성에 맞춰 전환됩니다. 기사 제목 글자는 표시하지 않습니다.",12,false);
        note.setTextColor(0xff61778e);body.addView(note,lp(-1,-2,9));
        Button reviewButton=btn("아나운서 대본 검수 · 정중한 방송체 정리",0xffe7f2f3,MINT);
        body.addView(reviewButton,lp(-1,52,7));
        TextView reviewHint=text("쉼표·마침표·일부 명백한 종결어미만 자동 보정합니다. 뜻이 불분명한 반말·하대 표현은 검토 후 수정하셔야 합니다.",12,false);
        reviewHint.setTextColor(0xff61778e);body.addView(reviewHint,lp(-1,-2,7));
        reviewButton.setOnClickListener(v->reviewEditorScript());
        Button sample=btn("예시 뉴스 넣기",0xffe7f2f3,MINT);body.addView(sample,lp(-1,46,10));
        sample.setOnClickListener(v->editor.setText("경제 뉴스 1\n필리핀 정부는 오늘 산업 투자와 고용 관련 계획을 발표했습니다. 구체적인 집행 일정은 추가 발표를 통해 확인해야 합니다.\n===\n사회 뉴스 2\n교육부는 학교 지원 현황을 점검하고 있다고 밝혔습니다. 후속 일정은 공식 발표를 통해 확인하겠습니다."));
        TextView musicHeader=text("03  활기찬 오프닝 음악 · MP4 자동 적용",17,true);body.addView(musicHeader,lp(-1,-2,23));
        TextView openingHelp=text("새롭게 제작한 밝고 활기찬 6초 오프닝 음악이 기본 설치되며 MP4를 제작할 때마다 자동으로 재생됩니다. 직접 준비한 다른 오프닝 WAV가 있으면 아래 버튼으로 교체할 수 있습니다.",12,false);
        openingHelp.setTextColor(0xff61778e);body.addView(openingHelp,lp(-1,-2,7));
        String openingMessage;
        try{
            OpeningMusicA.ensureInstalled(this);
            openingMessage=AppPrefs.get(this).getBoolean("opening_a_builtin",false)?
                "활기찬 6초 오프닝 등록 완료 · MP4마다 자동 적용":
                "사용자 원본 A안 등록 완료 · MP4에 자동 적용";
        }catch(IOException error){
            openingMessage="음악 준비 오류 · "+error.getMessage();
        }
        openingAStatus=text(openingMessage,13,true);
        body.addView(openingAStatus,lp(-1,-2,7));
        Button chooseOpening=btn("원본 A안 WAV로 교체 (선택)",0xffe7f2f3,MINT);
        body.addView(chooseOpening,lp(-1,51,9));
        chooseOpening.setOnClickListener(v->{
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.setType("audio/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(pick,OPENING_PICKER);
        });
        Button listenOpening=btn("오프닝 음악 미리 듣기",0xffe3eff2,DARK);body.addView(listenOpening,lp(-1,52,8));
        listenOpening.setOnClickListener(v->{try{if(openingPreview!=null)openingPreview.release();openingPreview=new android.media.MediaPlayer();openingPreview.setDataSource(OpeningMusicA.ensureInstalled(this).getAbsolutePath());openingPreview.prepare();openingPreview.start();}catch(Exception ex){updateStatus("음악 재생 실패: "+ex.getMessage());}});
        TextView productionHeader=text("방송 영상 제작",20,true);body.addView(productionHeader,lp(-1,-2,25));
        coverPreview=new ImageView(this);coverPreview.setContentDescription("MP4 표지 미리보기");coverPreview.setAdjustViewBounds(true);coverPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);body.addView(coverPreview,lp(-1,240,8));
        Button changeCover=btn("기본 표지 변경 · 갤러리",0xffe3eff2,DARK);body.addView(changeCover,lp(-1,48,5));changeCover.setOnClickListener(v->pickPhoto(NewsImagePack.COVER_SLOT));
        Button restoreCover=btn("기본 표지로 복원",0xffe3eff2,DARK);body.addView(restoreCover,lp(-1,48,5));restoreCover.setOnClickListener(v->resetCover());
        body.addView(text("변경한 표지는 자동 저장되며 다음 MP4 제작부터 적용됩니다.",12,false),lp(-1,-2,5));
        status=text("음성 엔진을 준비하고 있습니다.",13,false);status.setTextColor(0xff61778e);body.addView(status,lp(-1,-2,8));
        jobStatus=text("제작 상태: "+AppPrefs.get(this).getString("status","작업 기록 없음"),14,true);
        jobStatus.setTextColor(0xffe01616);
        jobStatus.setBackground(rounded(0xffffeded,dp(this,12)));
        jobStatus.setPadding(dp(this,12),dp(this,13),dp(this,12),dp(this,13));
        body.addView(jobStatus,lp(-1,-2,10));
        renderProgress=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        renderProgress.setMax(100);renderProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff12a45a));
        body.addView(renderProgress,lp(-1,15,9));
        etaText=text("남은 시간 계산 중",14,true);
        etaText.setTextColor(0xffe01616);body.addView(etaText,lp(-1,-2,8));
        refreshRenderProgress();
        LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.HORIZONTAL);body.addView(controls,lp(-1,53,15));
        Button preview=btn("미리 듣기",0xffe3eff2,DARK);controls.addView(preview,new LinearLayout.LayoutParams(0,-1,1));
        Button stop=btn("정지",0xffe3eff2,DARK);LinearLayout.LayoutParams stopP=new LinearLayout.LayoutParams(0,-1,1);stopP.leftMargin=dp(this,6);controls.addView(stop,stopP);
        Button play=btn("읽기 시작",0xff63ddbd,0xff0b2936);LinearLayout.LayoutParams playP=new LinearLayout.LayoutParams(0,-1,1);playP.leftMargin=dp(this,6);controls.addView(play,playP);
        videoCheck=new CheckBox(this);
        videoCheck.setText("뉴스 MP4 제작 (해제하면 WAV만 저장)");
        videoCheck.setTextColor(DARK);
        videoCheck.setChecked(AppPrefs.videoEnabled(this));
        body.addView(videoCheck,lp(-1,-2,12));
        Button quality=btn("영상 품질 · 고급 설정",0xffe3eff2,DARK);body.addView(quality,lp(-1,52,8));
        String[] qualityLabels={"카카오톡 경량형 · 720p / 15fps (기본)","표준 HD · 720p / 24fps","고급 고화질 · 1080p / 30fps"};
        NewsVideoComposer.Quality[] qualities={NewsVideoComposer.Quality.ULTRA,NewsVideoComposer.Quality.KAKAO,NewsVideoComposer.Quality.FULL};
        TextView qualityCurrent=text(qualityLabels[java.util.Arrays.asList(qualities).indexOf(AppPrefs.videoQuality(this))],14,true);body.addView(qualityCurrent,lp(-1,-2,5));
        quality.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setTitle("영상 품질 선택 · 고급 설정").setSingleChoiceItems(qualityLabels,java.util.Arrays.asList(qualities).indexOf(AppPrefs.videoQuality(this)),(dialog,which)->{AppPrefs.setVideoQuality(this,qualities[which]);qualityCurrent.setText(qualityLabels[which]);dialog.dismiss();}).setNegativeButton("취소",null).show());
        CheckBox pageMode=new CheckBox(this);pageMode.setText("본문 페이지 전환 (해제하면 부드러운 스크롤)");
        pageMode.setChecked(AppPrefs.pageMode(this));pageMode.setOnCheckedChangeListener((b,on)->AppPrefs.get(this).edit().putBoolean("page_mode",on).apply());
        body.addView(pageMode,lp(-1,-2,4));
        CheckBox keepWav=new CheckBox(this);keepWav.setText("MP4와 함께 WAV 원본도 저장");
        keepWav.setChecked(AppPrefs.keepWav(this));keepWav.setOnCheckedChangeListener((b,on)->AppPrefs.get(this).edit().putBoolean("keep_wav",on).apply());
        body.addView(keepWav,lp(-1,-2,4));
        TextView formatHelp=text("MP4 Fast Start 자동 적용 · 실제 용량은 영상 내용과 인코더에 따라 달라집니다.",14,true);
        formatHelp.setTextColor(0xff61778e);body.addView(formatHelp,lp(-1,-2,7));
        Button save=btn(videoCheck.isChecked()?"영상 제작":"WAV 음성 자동 생성 및 다운로드 저장",0xff0756dc,Color.WHITE);
        body.addView(save,lp(-1,55,12));
        Button lastVideo=btn("최근 저장된 MP4 바로 열기",0xffe7f2f3,DARK);
        body.addView(lastVideo,lp(-1,50,9));
        lastVideo.setOnClickListener(v->openLastVideo());
        TextView distributionHeader=text("방송 배포",20,true);body.addView(distributionHeader,lp(-1,-2,18));
        Button driveUpload=btn("HD 영상 Google Drive에 저장",0xffffd500,DARK);body.addView(driveUpload,lp(-1,52,8));
        driveUpload.setOnClickListener(v->shareUri("last_mp4_uri","video/mp4","Google Drive 앱에 저장"));
        body.addView(text("공유 목록에서 Drive 선택 → 업로드. 다른 사람에게 링크를 보낼 때만 Drive에서 공유 권한을 설정하세요.",13,false),lp(-1,-2,5));
        Button shareVideo=btn("카카오톡에 경량 MP4 공유",0xffffd500,DARK);
        body.addView(shareVideo,lp(-1,49,8));
        shareVideo.setOnClickListener(v->shareLast());
        videoCheck.setOnCheckedChangeListener((button,isChecked)->{
            AppPrefs.get(this).edit().putBoolean("video",isChecked).apply();
            save.setText(isChecked?"영상 제작":"WAV 음성 자동 생성 및 다운로드 저장");
        });
        TextView foot=text("엔진·목소리·낭독 스타일을 저장하고 WAV 자동 생성에도 동일하게 적용합니다. 여성 음성 여부와 낭독 품질은 미리 듣기로 확인하세요. 긴 원고는 자동 분할·결합합니다.",12,false);
        foot.setTextColor(0xff61778e);body.addView(foot,lp(-1,-2,16));
        preview.setOnClickListener(v->speakNow(NewsBroadcastSegments.playback(editor.getText().toString()),true));
        play.setOnClickListener(v->speakNow(NewsBroadcastSegments.playback(editor.getText().toString()),false));
        stop.setOnClickListener(v->{taskToken++;playbackSegments.clear();playbackIndex=-1;playbackToken=-1;if(tts!=null)tts.stop();updateStatus("낭독 정지됨");});
        save.setOnClickListener(v->queueManualSave());
        // Keep the existing controls and listeners; present them in six sequential steps.
        for(View item:new View[]{note,reviewButton,reviewHint,sample}){body.removeView(item);body.addView(item,body.indexOfChild(photoHeader));}
        Button voicePreview=btn("음성 미리 듣기",0xffe3eff2,DARK);
        body.addView(voicePreview,body.indexOfChild(scriptHeader),lp(-1,52,10));
        voicePreview.setOnClickListener(v->speakNow("안녕하십니까. 오늘의 종합뉴스를 전해드립니다.",true));
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        if(android.os.Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            if(android.os.Build.VERSION.SDK_INT>=30){
                android.graphics.Insets safe=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout()|android.view.WindowInsets.Type.ime());
                view.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            }
            return insets;
        });
        Button home=btn("⌂ 메인 화면으로",DARK,Color.WHITE);root.addView(home,lp(-1,48,0));
        TextView stepTitle=text("",22,true);root.addView(stepTitle,lp(-1,-2,8));
        android.widget.ProgressBar stepProgress=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);stepProgress.setMax(6);root.addView(stepProgress,lp(-1,12,4));
        ScrollView menuScroll=new ScrollView(this);LinearLayout menu=new LinearLayout(this);menu.setOrientation(LinearLayout.VERTICAL);menu.setPadding(dp(this,16),dp(this,12),dp(this,16),dp(this,16));menuScroll.addView(menu);
        menu.addView(text("NewsVoice v7.5 Manual Lite",22,true));
        menu.addView(text("뉴스 제작 순서",18,true),lp(-1,-2,6));
        homeStatus=text("대본과 사진을 직접 등록하세요.",14,false);root.addView(homeStatus,lp(-1,-2,8));
        String[] labels={"음성 설정","대본 등록","사진 등록","오프닝 음악","영상 제작","방송 배포"};
        String[] descriptions={"아나운서 음성·속도","TXT 파일 선택·수정","표지 및 뉴스 사진 8장","음악 선택·교체","영상 품질 선택·제작","카카오톡·공유"};
        View[] targets={voiceHeader,scriptHeader,photoHeader,musicHeader,productionHeader,distributionHeader};
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(LinearLayout.VERTICAL);nav.setPadding(dp(this,8),dp(this,6),dp(this,8),dp(this,8));
        LinearLayout navRow=new LinearLayout(this);nav.addView(navRow,lp(-1,-2,0));
        Button previous=btn("← 이전",0xffe3eff2,DARK);navRow.addView(previous,new LinearLayout.LayoutParams(0,dp(this,60),1));
        Button next=btn("",DARK,Color.WHITE);next.setTextSize(16);navRow.addView(next,new LinearLayout.LayoutParams(0,dp(this,60),3));
        Button bottomHome=btn("⌂ 메인 메뉴",0xffe3eff2,DARK);nav.addView(bottomHome,lp(-1,48,4));
        int[] current={-1};
        java.util.function.IntConsumer showStep=index->{
            current[0]=index;inWizard=true;AppPrefs.get(this).edit().putInt("wizard_step",index).apply();
            int start=body.indexOfChild(targets[index]),end=index+1<targets.length?body.indexOfChild(targets[index+1]):body.getChildCount();
            for(int k=0;k<body.getChildCount();k++){View child=body.getChildAt(k);child.setVisibility(k>=start&&k<end&&(child!=undo||undo.getTag()!=null)?View.VISIBLE:View.GONE);}
            menuScroll.setVisibility(View.GONE);home.setVisibility(View.VISIBLE);sc.setVisibility(View.VISIBLE);nav.setVisibility(View.VISIBLE);stepTitle.setVisibility(View.VISIBLE);stepProgress.setVisibility(View.VISIBLE);
            stepTitle.setText(String.format(Locale.KOREA,"%02d  %s  ·  %d / 6",index+1,labels[index],index+1));stepProgress.setProgress(index+1);
            previous.setVisibility(index==0?View.GONE:View.VISIBLE);
            next.setText(index==5?"완료 · 메인":index==4?"제작 완료 후 방송 배포 →":"저장하고 다음: "+labels[index+1]+" →");
            sc.post(()->sc.scrollTo(0,0));
        };
        Button[] rows=new Button[6];
        for(int i=0;i<labels.length;i++){final int index=i;Button row=btn("",0xffe7f1f6,DARK);row.setTextSize(18);row.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);row.setPadding(dp(this,18),0,dp(this,12),0);rows[i]=row;menu.addView(row,lp(-1,72,8));row.setOnClickListener(v->showStep.accept(index));}
        Button resume=btn("이어서 작업하기",DARK,Color.WHITE);menu.addView(resume,lp(-1,55,12));resume.setOnClickListener(v->showStep.accept(Math.max(0,Math.min(5,AppPrefs.get(this).getInt("wizard_step",0)))));
        Runnable showHome=()->{current[0]=-1;sc.setVisibility(View.GONE);home.setVisibility(View.GONE);nav.setVisibility(View.GONE);stepTitle.setVisibility(View.GONE);stepProgress.setVisibility(View.GONE);menuScroll.setVisibility(View.VISIBLE);int done=AppPrefs.get(this).getInt("wizard_done",0);for(int i=0;i<6;i++){boolean complete=(done&(1<<i))!=0;if(i==1)complete=!editor.getText().toString().trim().isEmpty();if(i==2)complete=NewsImagePack.count(this)==8;rows[i].setText(String.format(Locale.KOREA,"%02d  %s  %s\n%s",i+1,labels[i],complete?"✓":"›",descriptions[i]));}};
        returnToMain=()->{if(current[0]==0&&ready)persistVoiceSettings();
            if(getCurrentFocus()!=null){((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getCurrentFocus().getWindowToken(),0);getCurrentFocus().clearFocus();}
            inWizard=false;showHome.run();};
        home.setOnClickListener(v->returnToMain.run());bottomHome.setOnClickListener(v->returnToMain.run());previous.setOnClickListener(v->showStep.accept(current[0]-1));
        next.setOnClickListener(v->{int index=current[0];if(index<0)return;
            if(index==0&&ready)persistVoiceSettings();
            if(index==1&&editor.getText().toString().trim().isEmpty()){updateStatus("대본을 등록하세요.");return;}
            if(index==4){SharedPreferences p=AppPrefs.get(this);if(p.getBoolean("render_active",false)||p.getInt("render_percent",0)!=100||p.getString("last_mp4_uri","").isEmpty()){updateStatus("MP4 영상 제작을 완료한 뒤 이동하세요.");return;}}
            AppPrefs.get(this).edit().putInt("wizard_done",AppPrefs.get(this).getInt("wizard_done",0)|(1<<index)).apply();
            if(index==5)returnToMain.run();else showStep.accept(index+1);
        });
        root.addView(menuScroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));root.addView(nav,lp(-1,-2,0));
        setContentView(root);root.requestApplyInsets();showHome.run();
        if(android.os.Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::onBackPressed);
        jobListener=(prefs,key)->{
            if("status".equals(key)||"render_percent".equals(key)||"render_eta_ms".equals(key)||"render_stage".equals(key)||"render_active".equals(key))
                main.post(this::refreshRenderProgress);
        };
        AppPrefs.get(this).registerOnSharedPreferenceChangeListener(jobListener);
        try {
            currentEngine=AppPrefs.enginePackage(this);
            tts = new TextToSpeech(this, this, currentEngine.isEmpty()?null:currentEngine);
        } catch (RuntimeException e) {
            updateStatus("TTS 시작 오류: " + e.getClass().getSimpleName());
        }
    }
    private float rate() { return 0.65f+speedBar.getProgress()*0.05f; }
    private float pitch() { return 0.80f+pitchBar.getProgress()*0.05f; }

    @Override public void onInit(int code) {
        // Some devices report TTS initialization asynchronously or lack a Korean voice.
        main.post(() -> finishInitialization(code));
    }
    private void finishInitialization(int code) {
        if(isFinishing() || isDestroyed()) return;
        if(code != TextToSpeech.SUCCESS || tts == null) {
            updateStatus("TTS 엔진을 초기화할 수 없습니다. 음성 설정을 확인하세요.");
            return;
        }
        try {
            int lang = tts.setLanguage(Locale.KOREAN);
            if(lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                updateStatus("한국어 음성 데이터가 없습니다. Google TTS 한국어 음성을 설치하세요.");
                return;
            }
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) {
                    updateStatus(utteranceId.startsWith("save_") ? "WAV 음성을 생성하는 중..." : "뉴스를 낭독하고 있습니다.");
                }
                @Override public void onDone(String utteranceId) {
                    if(utteranceId.startsWith("save_")) updateStatus("WAV 구간 생성 완료");
                    else if(utteranceId.startsWith("play_")) main.post(() -> advancePlayback(utteranceId));
                }
                @Override public void onError(String utteranceId) {
                    main.post(() -> {
                        if(utteranceId.startsWith("play_")) {
                            if(!isCurrentPlayback(utteranceId))return;
                            recoverPlaybackChunk("TTS 엔진 오류");
                        }else updateStatus("음성 합성 오류. 다른 한국어 음성을 선택해 주세요.");
                    });
                }
            });
            boolean googleInstalled=false;
            for(TextToSpeech.EngineInfo e:tts.getEngines())if(AppPrefs.GOOGLE_TTS.equals(e.name))googleInstalled=true;
            if(!googleInstalled){updateStatus("Google TTS를 설치하고 앱을 다시 실행하세요.");return;}
            currentEngine=AppPrefs.GOOGLE_TTS;
            List<Voice> voices = new ArrayList<>();
            try {
                if(tts.getVoices() != null) {
                    for(Voice v : tts.getVoices())
                        if(v != null && v.getLocale() != null && "ko".equals(v.getLocale().getLanguage())) voices.add(v);
                }
            } catch (RuntimeException ignored) {
                // Some system TTS engines omit a usable list; default Korean voice remains available.
            }
            voices.sort(Comparator.comparingInt((Voice v)->scoreVoice(v)).reversed());
            koreanVoices.clear();
            koreanVoices.addAll(voices);
            List<String> names = new ArrayList<>();
            for(Voice v : koreanVoices) names.add(v.getName() + " · " + v.getLocale().toLanguageTag() +
                (v.isNetworkConnectionRequired()?" · 인터넷 음성":" · 오프라인 음성"));
            if(names.isEmpty()) names.add("기본 한국어 목소리");
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names);
            voicesSpinner.setAdapter(adapter);
            voicesSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int pos, long id) {
                    if(pos < koreanVoices.size() && tts != null) {
                        try {
                            if(tts.setVoice(koreanVoices.get(pos))==TextToSpeech.SUCCESS&&ready)persistVoiceSettings();
                        } catch(RuntimeException ignored) {}
                    }
                }
                @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
            });
            String savedVoice = AppPrefs.voiceName(this);
            for(int v=0;v<koreanVoices.size();v++){
                if(savedVoice.equals(koreanVoices.get(v).getName())) {voicesSpinner.setSelection(v);break;}
            }
            ready = true;
            updateStatus("준비 완료 · TTS 엔진 "+currentEngine+" · 한국어 목소리 "+koreanVoices.size()+"개");
        } catch(RuntimeException e) {
            ready = false;
            updateStatus("TTS 초기화 오류: " + e.getClass().getSimpleName());
        }
    }
    private int scoreVoice(Voice v){
        String n=v.getName().toLowerCase(Locale.ROOT);int s=0;
        if(n.matches(".*(female|woman|yuna|sunhi|seoyeon|heami|sora|jiyeon|suji|여성|서연|유나|선희).*"))s+=10;
        if(n.matches(".*(male|남성).*"))s-=20;
        if(!v.isNetworkConnectionRequired())s+=3;
        return s;
    }
    private void configure() {
        tts.setLanguage(Locale.KOREAN);
        int selected=voicesSpinner.getSelectedItemPosition();
        if(selected>=0&&selected<koreanVoices.size())tts.setVoice(koreanVoices.get(selected));
        tts.setSpeechRate(rate());tts.setPitch(pitch());
    }
    private List<String> chunks(String text){
        List<String> result=new ArrayList<>();int max=Math.min(1000,TextToSpeech.getMaxSpeechInputLength()-100);
        String remaining=text.trim();
        while(remaining.length()>0){
            if(remaining.length()<=max){result.add(remaining);break;}
            int limit=Math.min(max,remaining.length());int cut=-1;
            for(int i=limit-1;i>=limit/2;i--){char c=remaining.charAt(i);if(c==' '||c=='\n'||c=='.'||c=='!'||c=='?'){cut=i+1;break;}}
            if(cut<1)cut=limit;
            result.add(remaining.substring(0,cut).trim());remaining=remaining.substring(cut).trim();
        }return result;
    }
    private boolean isCurrentPlayback(String utteranceId){
        return playbackIndex>=0 && playbackToken==taskToken &&
            utteranceId.equals("play_"+playbackToken+"_"+playbackIndex);
    }
    private void advancePlayback(String utteranceId){
        if(!isCurrentPlayback(utteranceId))return;
        if(playbackIndex+1>=playbackSegments.size()){
            playbackSegments.clear();
            playbackIndex=-1;
            playbackToken=-1;
            updateStatus("낭독 완료");
        }else{
            playbackIndex++;
            speakPlaybackChunk();
        }
    }
    // Read the supplied script verbatim. Splitting is only a TTS engine transport detail.
    // On a rejected segment, retry smaller fragments without rewriting the user's words.
    private void recoverPlaybackChunk(String reason){
        if(playbackIndex<0||playbackIndex>=playbackSegments.size())return;
        String failed=playbackSegments.get(playbackIndex);
        if(failed.length()>1){
            int midpoint=failed.length()/2;
            int cut=midpoint;
            for(int d=0;d<Math.min(80,midpoint);d++){
                if(midpoint+d<failed.length() && Character.isWhitespace(failed.charAt(midpoint+d))){cut=midpoint+d+1;break;}
                if(midpoint-d>0 && Character.isWhitespace(failed.charAt(midpoint-d))){cut=midpoint-d+1;break;}
            }
            if(cut<=0||cut>=failed.length())cut=midpoint;
            playbackSegments.set(playbackIndex,failed.substring(0,cut));
            playbackSegments.add(playbackIndex+1,failed.substring(cut));
            speakPlaybackChunk();
        }else{
            // A single unsupported character cannot block the rest of the script.
            updateStatus("읽을 수 없는 문자 1개를 건너뛰고 낭독을 계속합니다.");
            advancePlayback("play_"+playbackToken+"_"+playbackIndex);
        }
    }
    private void speakPlaybackChunk(){
        if(playbackToken!=taskToken||playbackIndex<0||playbackIndex>=playbackSegments.size())return;
        int result;
        try{
            result=tts.speak(playbackSegments.get(playbackIndex),TextToSpeech.QUEUE_ADD,
                new Bundle(),"play_"+playbackToken+"_"+playbackIndex);
        }catch(RuntimeException ex){
            recoverPlaybackChunk("TTS 실행 오류");
            return;
        }
        if(result!=TextToSpeech.SUCCESS){
            recoverPlaybackChunk("TTS 요청 거절");
        }else updateStatus("뉴스 낭독 중: "+(playbackIndex+1)+"/"+playbackSegments.size()+" 구간");
    }
    private void speakNow(String src,boolean preview){
        if(!ready){updateStatus("TTS 엔진이 아직 준비되지 않았습니다.");return;}
        if(src.trim().isEmpty()){updateStatus("원고를 입력하세요.");return;}
        try {
            taskToken++;
            playbackSegments.clear();
            playbackIndex=-1;
            playbackToken=-1;
            tts.stop();
            configure();
            persistVoiceSettings();
            // Only one chunk is queued at a time to avoid overwhelming TTS engines.
            playbackSegments=chunks(src);
            if(playbackSegments.isEmpty()){updateStatus("읽을 원고가 없습니다.");return;}
            playbackToken=taskToken;
            playbackIndex=0;
            lastQueuedIndex=playbackSegments.size()-1;
            speakPlaybackChunk();
        }catch(RuntimeException e){
            playbackSegments.clear();
            playbackIndex=-1;
            playbackToken=-1;
            updateStatus("낭독 실행 오류: "+e.getClass().getSimpleName());
        }
    }
    private void persistVoiceSettings(){
        int selected=voicesSpinner.getSelectedItemPosition();
        String voice=(selected>=0 && selected<koreanVoices.size())?koreanVoices.get(selected).getName():"";
        AppPrefs.get(this).edit().putString("engine",currentEngine).putString("voice",voice)
            .putFloat("speed",rate()).putFloat("pitch",pitch()).putInt("preset",selectedPreset).apply();
    }
    private void shareLast(){
        String raw=AppPrefs.get(this).getString("last_mp4_uri", "");
        if(raw.isEmpty()){updateStatus("먼저 MP4를 제작하세요.");return;}
        try{
            Intent send=new Intent(Intent.ACTION_SEND);
            send.setType("video/mp4");
            send.putExtra(Intent.EXTRA_STREAM,Uri.parse(raw));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send,"뉴스 동영상 공유"));
        }catch(Exception e){updateStatus("영상 공유 실패: "+e.getMessage());}
    }
    private void shareUri(String key,String mime,String title){
        String raw=AppPrefs.get(this).getString(key,"");if(raw.isEmpty()){Toast.makeText(this,"먼저 방송 영상을 제작하세요.",Toast.LENGTH_SHORT).show();return;}
        Intent send=new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,Uri.parse(raw)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send,title));
    }
    private void openLastVideo(){
        String value=AppPrefs.get(this).getString("last_mp4_uri","");
        if(value.isEmpty()){
            updateStatus("저장된 MP4 기록이 없습니다. 아래 제작 상태를 확인하세요.");
            return;
        }
        try {
            Intent view=new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(Uri.parse(value),"video/mp4");
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(view);
        }catch(ActivityNotFoundException | SecurityException ex){
            updateStatus("MP4 열기 오류: "+ex.getClass().getSimpleName()+
                ". 내 파일 → 다운로드 → NewsVoice v7.0 → 날짜별 폴더에서 확인하세요.");
        }
    }
    private String reviewEditorScript(){
        BroadcastScriptReview.Result result=BroadcastScriptReview.review(editor.getText().toString());
        if(!result.reviewed.equals(editor.getText().toString().trim())){
            editor.setText(result.reviewed);
            editor.setSelection(editor.length());
        }
        updateStatus(result.summary());
        return result.approved()?result.reviewed:null;
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==BATCH_PICKER){
            if(resultCode!=RESULT_OK||data==null)return;
            ArrayList<Uri> selected=new ArrayList<>();
            android.content.ClipData clip=data.getClipData();
            if(clip!=null)for(int i=0;i<clip.getItemCount();i++)selected.add(clip.getItemAt(i).getUri());else if(data.getData()!=null)selected.add(data.getData());
            if(selected.size()!=8||new java.util.HashSet<>(selected).size()!=8){updateStatus("서로 다른 사진 8장을 선택해주세요.");Toast.makeText(this,"사진 8장을 선택해주세요.",Toast.LENGTH_LONG).show();return;}
            StringBuilder order=new StringBuilder();
            for(int i=0;i<8;i++){Uri uri=selected.get(i);String name=uri.getLastPathSegment();try(android.database.Cursor cursor=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);}catch(Exception ignored){}order.append(i+1).append("번: ").append(name).append('\n');}
            new android.app.AlertDialog.Builder(this).setTitle("등록 순서 확인 · 기존 기사 사진 교체").setMessage(order.toString()).setNegativeButton("취소",null).setPositiveButton("8장 등록",(d,w)->{String script=editor.getText().toString();packTasks.execute(()->{try{NewsImagePack.replaceEight(this,selected,script);runOnUiThread(()->{schedulePhotos();updateStatus("뉴스 사진 8장 등록 완료");Toast.makeText(this,"8장 등록 완료",Toast.LENGTH_SHORT).show();});}catch(Exception e){runOnUiThread(()->{updateStatus("일괄 등록 실패: "+e.getMessage());Toast.makeText(this,"일괄 등록 실패 · 기존 사진 유지",Toast.LENGTH_LONG).show();});}});}).show();return;
        }
        if(requestCode>=PHOTO_PICKER&&requestCode<PHOTO_PICKER+thumbnails.length){
            if(resultCode!=RESULT_OK||data==null||data.getData()==null)return;
            Uri uri=data.getData();
            String script=editor.getText().toString();
            int slot=requestCode-PHOTO_PICKER;
            packTasks.execute(()->{
                try{
                    NewsImagePack.replace(this,slot,uri,script);
                    runOnUiThread(()->{if(!isDestroyed()){schedulePhotos();updateStatus(slot==NewsImagePack.COVER_SLOT?"기본 표지 변경 · 자동 저장 완료":"사진 등록 완료");}});
                }catch(Exception e){updateStatus("사진 등록 실패: "+e.getMessage());}
            });
            return;
        }
        if(requestCode==SCRIPT_PICKER){
            if(resultCode!=RESULT_OK||data==null||data.getData()==null)return;
            try(InputStream input=getContentResolver().openInputStream(data.getData())){
                if(input==null)throw new IOException("선택한 대본 파일을 읽을 수 없습니다.");
                java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
                byte[] buf=new byte[8192];int n;
                while((n=input.read(buf))>=0){
                    if(bytes.size()+n>240000)throw new IOException("240KB 이하의 대본을 선택하세요.");
                    bytes.write(buf,0,n);
                }
                String script=new String(bytes.toByteArray(),StandardCharsets.UTF_8)
                    .replace("\uFEFF","").trim();
                if(script.isEmpty()||script.length()>60000)
                    throw new IOException("비어 있거나 너무 긴 대본입니다.");
                editor.setText(script);editor.setSelection(editor.length());
                updateStatus("대본 불러오기 완료 · 뉴스 자동 분리 및 제작 버튼을 누르세요.");
            }catch(Exception ex){updateStatus("대본 불러오기 오류: "+ex.getMessage());}
            return;
        }
        if(requestCode!=OPENING_PICKER||resultCode!=RESULT_OK||data==null||
           data.getData()==null)return;
        File target=new File(getFilesDir(),"newsvoice_opening_A.wav");
        File candidate=new File(getFilesDir(),"newsvoice_opening_candidate.wav");
        try(InputStream in=getContentResolver().openInputStream(data.getData());
            FileOutputStream out=new FileOutputStream(candidate)){
            if(in==null)throw new IOException("선택한 음악 파일을 읽을 수 없습니다.");
            byte[] buf=new byte[16384];int n;long bytes=0;
            while((n=in.read(buf))!=-1){
                bytes+=n;if(bytes>6L*1024*1024)
                    throw new IOException("6MB 이하의 WAV 파일을 선택해 주세요.");
                out.write(buf,0,n);
            }
            WavTools.Piece wav=WavTools.inspect(candidate);
            int format=(wav.format[0]&255)|((wav.format[1]&255)<<8);
            int bits=(wav.format[14]&255)|((wav.format[15]&255)<<8);
            int channels=(wav.format[2]&255)|((wav.format[3]&255)<<8);
            int hz=(wav.format[4]&255)|((wav.format[5]&255)<<8)|
                ((wav.format[6]&255)<<16)|((wav.format[7]&255)<<24);
            double length=(double)wav.dataLength/(hz*channels*2.);
            if(format!=1||bits!=16||channels<1||channels>2||
               hz<8000||hz>96000||length<5.5||length>6.3)
                throw new IOException("5.5~6.3초 PCM 16-bit WAV 음원만 사용할 수 있습니다.");
            java.nio.file.Files.move(candidate.toPath(),target.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            AppPrefs.get(this).edit().putBoolean("opening_a_builtin",false).apply();
            openingAStatus.setText("사용자 A안 원본 등록 완료 · "+String.format(Locale.KOREA,"%.1f",length)+"초 · 자동 적용");
            updateStatus("오프닝 음악이 등록됐습니다. 앞으로 MP4 첫 6초에 사용합니다.");
        }catch(Exception ex){
            openingAStatus.setText("음원 등록 실패 · 올바른 A안 WAV 파일을 확인하세요.");
            updateStatus("오프닝 WAV 오류: "+ex.getMessage());
        }finally{candidate.delete();}
    }
    private void queueManualSave(){
        if(!ready){updateStatus("한국어 음성 엔진이 준비되지 않았습니다.");return;}
        String text=editor.getText().toString();
        if(text.trim().isEmpty()){updateStatus("원고를 입력하세요.");return;}
        try {
            List<NewsStory> stories=NewsBroadcastSegments.build(text,"",true);
            int count=NewsBroadcastSegments.newsCount(stories),photos=NewsImagePack.count(this);
            if(AppPrefs.videoEnabled(this)&&photos>0){
                if(count>8){new android.app.AlertDialog.Builder(this).setTitle("사진 방송은 최대 8건입니다").setMessage("대본에서 "+count+"건을 인식했습니다. 뉴스 수를 확인하세요.").setPositiveButton("확인",null).show();return;}
                String missing=NewsImagePack.missing(this,count);
                if(!missing.isEmpty()){new android.app.AlertDialog.Builder(this).setTitle("사진 누락").setMessage("뉴스 "+count+"건 중 사진 "+missing+"번이 없습니다. 사진을 등록한 뒤 제작하세요.").setPositiveButton("확인",null).show();return;}
                if(photos!=count||!NewsImagePack.matches(this,stories)){
                    new android.app.AlertDialog.Builder(this).setTitle("뉴스와 사진 순서 확인")
                        .setMessage("인식 뉴스 "+count+"건 / 등록 사진 "+photos+"장. 1번부터 "+count+"번까지만 영상에 적용합니다. 대본과 사진의 순서가 일치합니까?")
                        .setNegativeButton("취소",null).setPositiveButton("일치 · 제작",(d,w)->{try{NewsImagePack.bind(this,stories);schedulePhotos();startManualSave(text);}catch(Exception e){updateStatus("사진 연결 실패: "+e.getMessage());}}).show();return;
                }
            }
            startManualSave(text);
        }catch(Exception e){updateStatus("제작 준비 실패: "+e.getMessage());}
    }
    private void startManualSave(String text){
        try {
            persistVoiceSettings();
            File inbox=new File(getFilesDir(),"inbox");
            if(!inbox.exists()&&!inbox.mkdirs())throw new IOException("원고 저장 폴더 오류");
            String filename="news_"+UUID.randomUUID().toString().replace("-","")+".txt";
            try(FileOutputStream stream=new FileOutputStream(new File(inbox,filename))){
                stream.write(text.getBytes(StandardCharsets.UTF_8));
            }
            Intent intent=new Intent(this,ManualRenderService.class);
            intent.putExtra(ManualRenderService.EXTRA_FILE,filename);
            AppPrefs.status(this,"사용자 요청 · 영상 제작 서비스 실행 중");
            startForegroundService(intent);
            updateStatus("영상 제작을 시작했습니다. 제작 상태와 알림에서 진행 과정을 확인하세요.");
        }catch(Exception e){
            AppPrefs.status(this,"영상 제작 시작 실패: "+e.getClass().getSimpleName()+" - "+e.getMessage());
            updateStatus("영상 제작 시작 실패: "+e.getMessage());
        }
    }
    @Override public void onDestroy(){
        taskToken++;
        if(openingPreview!=null){openingPreview.release();openingPreview=null;}
        if(jobListener!=null)AppPrefs.get(this).unregisterOnSharedPreferenceChangeListener(jobListener);
        if(tts!=null){
            try { tts.stop(); tts.shutdown(); } catch(RuntimeException ignored) {}
        }
        main.removeCallbacks(refreshPhotos);
        packTasks.shutdown();
        super.onDestroy();
    }
}
