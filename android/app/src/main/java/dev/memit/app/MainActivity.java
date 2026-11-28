package dev.memit.app;

import android.Manifest;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.graphics.BitmapFactory;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.util.LruCache;
import android.text.InputType;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import com.google.common.util.concurrent.ListenableFuture;
import dev.memit.app.widget.MemitWidget;
import dev.memit.app.widget.MemitWidgetLarge;
import dev.memit.app.widget.WidgetRefreshWorker;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;
import org.json.JSONArray;

public final class MainActivity extends AppCompatActivity {
    private CaptureViewModel model;
    private PreviewView camera;
    private ImageView review;
    private Button action, retake, switchButton, permissionButton;
    private View settingsButton;
    private FrameLayout screenPanel;
    private String currentPage="camera";
    private TextView status, recipient, cameraMessage;
    private View gate, progress;
    private ProcessCameraProvider provider;
    private ImageCapture imageCapture;
    private int lens = CameraSelector.LENS_FACING_BACK;
    private boolean cameraReady, cameraFailed;
    private int bindGeneration;
    private OrientationEventListener orientation;
    private final ExecutorService settingsIo = Executors.newSingleThreadExecutor();
    private final ExecutorService contentIo = Executors.newFixedThreadPool(2);
    private final ExecutorService photoIo = Executors.newFixedThreadPool(3);
    private final LruCache<String,Bitmap> thumbnails = new LruCache<String,Bitmap>(16*1024) {
        @Override protected int sizeOf(String key,Bitmap value){return Math.max(1,value.getByteCount()/1024);}
    };
    private final ActivityResultLauncher<String> permission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera();
                else {
                    cameraReady = false;
                    cameraMessage.setText("Камера выключена. Разрешение можно включить в настройках приложения.");
                    render(model.current());
                }
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        View root = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        camera = findViewById(R.id.camera);
        camera.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        camera.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        review = findViewById(R.id.review);
        action = findViewById(R.id.action);
        retake = findViewById(R.id.retake);
        settingsButton = findViewById(R.id.settings);
        screenPanel=findViewById(R.id.screen_panel);
        switchButton = findViewById(R.id.switch_camera);
        permissionButton = findViewById(R.id.permission);
        status = findViewById(R.id.status);
        recipient = findViewById(R.id.recipient);
        cameraMessage = findViewById(R.id.camera_message);
        gate = findViewById(R.id.camera_gate);
        progress = findViewById(R.id.progress);
        model = new ViewModelProvider(this).get(CaptureViewModel.class);
        model.state().observe(this, this::render);
        settingsButton.setOnClickListener(v -> openReward());
        findViewById(R.id.nav_gallery).setOnClickListener(v -> openGallery("all"));
        findViewById(R.id.nav_friends).setOnClickListener(v -> openFriends());
        findViewById(R.id.nav_settings).setOnClickListener(v -> openSettings());
        findViewById(R.id.nav_camera).setOnClickListener(v -> openCamera());
        permissionButton.setOnClickListener(v -> {
            if (hasPermission()) { startCamera(); return; }
            boolean asked = getPreferences(MODE_PRIVATE).getBoolean("camera_requested", false);
            if (asked && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            } else {
                getPreferences(MODE_PRIVATE).edit().putBoolean("camera_requested", true).apply();
                permission.launch(Manifest.permission.CAMERA);
            }
        });
        switchButton.setOnClickListener(v -> {
            lens = lens == CameraSelector.LENS_FACING_BACK ? CameraSelector.LENS_FACING_FRONT : CameraSelector.LENS_FACING_BACK;
            startCamera();
        });
        action.setOnClickListener(v -> {
            if (model.current().busy) return;
            if (!AppSettings.load(this).configured) { openConnection(); return; }
            if (AppSettings.load(this).token.isEmpty()) { openAuth(); return; }
            if (AppSettings.load(this).friendId==0) { openFriends(); return; }
            if (model.current().photo != null) openEditor();
            else capture();
        });
        retake.setOnClickListener(v -> model.retake());
        orientation = new OrientationEventListener(this) {
            @Override public void onOrientationChanged(int degrees) {
                if (degrees == ORIENTATION_UNKNOWN || imageCapture == null) return;
                int rotation = degrees >= 45 && degrees < 135 ? Surface.ROTATION_270
                        : degrees >= 135 && degrees < 225 ? Surface.ROTATION_180
                        : degrees >= 225 && degrees < 315 ? Surface.ROTATION_90 : Surface.ROTATION_0;
                imageCapture.setTargetRotation(rotation);
            }
        };
        page("camera",new View(this),false);
        if (savedInstanceState == null && !AppSettings.load(this).configured) root.post(this::openConnection);
        else if (savedInstanceState == null && AppSettings.load(this).token.isEmpty()) root.post(this::openAuth);
    }

    @Override protected void onResume() {
        super.onResume();
        orientation.enable();
        if (hasPermission()) startCamera();
        else { cameraReady = false; render(model.current()); }
        WidgetRefreshWorker.enqueue(this, false);
    }

    @Override protected void onPause() { orientation.disable(); super.onPause(); }
    @Override public void onBackPressed(){
        if(currentPage.equals("plus")){openFriends();return;}
        if(currentPage.equals("reward")){openSettings();return;}
        if(currentPage.equals("inventory")){openSettings();return;}
        if(currentPage.equals("photo")){openGallery("all");return;}
        if(!currentPage.equals("camera")&&!currentPage.equals("auth")&&!currentPage.equals("connection")){openCamera();return;}
        super.onBackPressed();
    }
    private void page(String name, View content, boolean editor) {
        currentPage=name;
        screenPanel.removeAllViews();
        screenPanel.addView(content,new FrameLayout.LayoutParams(-1,-1));
        screenPanel.setVisibility(name.equals("camera")?View.GONE:View.VISIBLE);
        findViewById(R.id.main_scroll).setVisibility(name.equals("camera")?View.VISIBLE:View.GONE);
        findViewById(R.id.nav_bar).setVisibility(editor?View.GONE:View.VISIBLE);
        int[] ids={R.id.nav_camera,R.id.nav_gallery,R.id.nav_friends,R.id.nav_settings};
        String[] names={"camera","gallery","friends","settings"};
        for(int i=0;i<ids.length;i++)((ViewGroup)findViewById(ids[i])).getChildAt(0).setBackground(names[i].equals(name)?MemitScreens.bg(this,MemitScreens.YELLOW,24):null);
    }
    private boolean showing(String name,View screen){return currentPage.equals(name)&&screenPanel.getChildAt(0)==screen;}
    private void openCamera(){page("camera",new View(this),false);((ScrollView)findViewById(R.id.main_scroll)).smoothScrollTo(0,0);}
    private void openGallery(String filter){
        LinearLayout body=MemitScreens.page(this,"Тёплые моменты","То, чем вы делитесь друг с другом");
        LinearLayout chips=MemitScreens.horizontal(this);
        String[] labels={"Все","Полученные","Мои фото"}, keys={"all","received","mine"};
        for(int i=0;i<labels.length;i++){final String key=keys[i];Button b=MemitScreens.button(this,labels[i],false);if(filter.equals(key)){b.setBackground(MemitScreens.bg(this,MemitScreens.INK,18));b.setTextColor(MemitScreens.WHITE);}b.setTextSize(12);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,MemitScreens.dp(this,48),1);p.rightMargin=MemitScreens.dp(this,8);chips.addView(b,p);b.setOnClickListener(v->openGallery(key));}
        MemitScreens.add(body,chips,22);
        MemitScreens.add(body,MemitScreens.text(this,"Первый момент уже ждёт тебя",13,false,MemitScreens.MUTED),16);
        TextView heading=MemitScreens.text(this,filter.equals("received")?"Полученные":filter.equals("mine")?"Мои фото":"Все моменты",20,true,MemitScreens.INK);MemitScreens.add(body,heading,18);
        GridLayout grid=new GridLayout(this);grid.setColumnCount(2);MemitScreens.add(body,grid,12);
        TextView loading=MemitScreens.text(this,"Загружаем фотографии…",14,false,MemitScreens.MUTED);MemitScreens.add(body,loading,12);
        View screen=MemitScreens.scroll(this,body);page("gallery",screen,false);
        if(filter.equals("mine")){loading.setVisibility(View.GONE);File[] files=PhotoArchive.list(this);if(files.length==0){MemitScreens.add(body,MemitScreens.text(this,"Сделанные снимки появятся здесь.",15,false,MemitScreens.MUTED),16);return;}for(File file:files){ImageView image=galleryImage();addGalleryCell(grid,image,"Мой снимок",()->openPhoto(file));loadLocalThumbnail(file,image,screen);}return;}
        AppSettings settings=AppSettings.load(this);if(settings.token.isEmpty()){loading.setVisibility(View.GONE);MemitScreens.add(body,MemitScreens.text(this,"Войдите, чтобы увидеть фотографии.",15,false,MemitScreens.MUTED),16);return;}
        contentIo.execute(()->{try{JSONArray items=new ApiClient(settings).list("photos?userId="+settings.userId+"&type="+filter);runOnUiThread(()->{
            if(!showing("gallery",screen))return;
            loading.setVisibility(View.GONE);
            if(items.length()==0){MemitScreens.add(body,MemitScreens.text(this,"Пока здесь нет фотографий.",15,false,MemitScreens.MUTED),16);return;}
            for(int i=0;i<items.length();i++){try{JSONObject item=items.getJSONObject(i);ImageView image=galleryImage();String label=item.optLong("senderId")==settings.userId?"Ты · "+shortTime(item):"Получено · "+shortTime(item);addGalleryCell(grid,image,label,()->openPhoto(item));loadGalleryImage(settings,item,image,screen);}catch(Exception ignored){}}
        });}catch(Exception e){runOnUiThread(()->{if(showing("gallery",screen)){loading.setVisibility(View.GONE);MemitScreens.add(body,MemitScreens.text(this,ApiClient.readableError(e),14,false,MemitScreens.MUTED),16);}});}});
    }
    private String shortTime(JSONObject item){String s=item.optString("createdAt","");return s.length()>15?s.substring(11,16):"";}
    private ImageView galleryImage(){ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackground(MemitScreens.bg(this,0xFFE9E2DA,18));return image;}
    private void addGalleryCell(GridLayout grid,ImageView image,String label,Runnable click){LinearLayout cell=MemitScreens.vertical(this);GridLayout.LayoutParams p=new GridLayout.LayoutParams();p.width=(getResources().getDisplayMetrics().widthPixels-MemitScreens.dp(this,60))/2;p.height=-2;p.setMargins(0,0,MemitScreens.dp(this,12),MemitScreens.dp(this,18));grid.addView(cell,p);cell.addView(image,new LinearLayout.LayoutParams(-1,MemitScreens.dp(this,164)));MemitScreens.add(cell,MemitScreens.text(this,label,13,true,MemitScreens.INK),8);cell.setOnClickListener(v->click.run());}
    private void loadGalleryImage(AppSettings settings,JSONObject item,ImageView image,View screen){
        try{
            String key=settings.cacheKey()+":"+item.getLong("id")+":"+item.getString("imageUrl");
            Bitmap cached=thumbnails.get(key);if(cached!=null){image.setImageBitmap(cached);return;}
            photoIo.execute(()->{try{byte[] bytes=new ApiClient(settings).download(new ApiClient.Photo(item.getLong("id"),item.getString("imageUrl")));BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=4;Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(bitmap!=null){thumbnails.put(key,bitmap);runOnUiThread(()->{if(showing("gallery",screen))image.setImageBitmap(bitmap);});}}catch(Exception e){runOnUiThread(()->{if(showing("gallery",screen))image.setContentDescription("Не удалось загрузить фото. Нажмите, чтобы повторить.");});}});
        }catch(Exception ignored){}
    }
    private void loadLocalThumbnail(File file,ImageView image,View screen){
        String key="local:"+file.getAbsolutePath()+":"+file.lastModified();
        Bitmap cached=thumbnails.get(key);if(cached!=null){image.setImageBitmap(cached);return;}
        photoIo.execute(()->{BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=4;Bitmap bitmap=BitmapFactory.decodeFile(file.getAbsolutePath(),o);if(bitmap!=null){thumbnails.put(key,bitmap);runOnUiThread(()->{if(showing("gallery",screen))image.setImageBitmap(bitmap);});}});
    }
    private void openPhoto(File file){BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=2;showPhoto(BitmapFactory.decodeFile(file.getAbsolutePath(),o));}
    private void openPhoto(JSONObject item){AppSettings settings=AppSettings.load(this);View screen=screenPanel.getChildAt(0);settingsIo.execute(()->{try{byte[] bytes=new ApiClient(settings).download(new ApiClient.Photo(item.getLong("id"),item.getString("imageUrl")));BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=2;Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);runOnUiThread(()->{if(showing("gallery",screen))showPhoto(bitmap);});}catch(Exception e){runOnUiThread(()->{if(showing("gallery",screen))Toast.makeText(this,ApiClient.readableError(e),Toast.LENGTH_LONG).show();});}});}
    private void showPhoto(Bitmap bitmap){if(bitmap==null)return;LinearLayout body=MemitScreens.page(this,"Момент","Фото из галереи");Button back=MemitScreens.button(this,"← Назад",false);MemitScreens.add(body,back,12);back.setOnClickListener(v->openGallery("all"));ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setAdjustViewBounds(true);MemitScreens.add(body,image,24);page("photo",MemitScreens.scroll(this,body),true);}
    private void openFriends(){
        LinearLayout body=MemitScreens.page(this,"Твои близкие","Маленький круг. Большая любовь.");
        EditText search=new EditText(this);search.setSingleLine();search.setHint("Имя или @ник друга");search.setBackground(MemitScreens.bg(this,MemitScreens.WHITE,18));search.setPadding(MemitScreens.dp(this,16),0,MemitScreens.dp(this,16),0);search.setMinHeight(MemitScreens.dp(this,48));MemitScreens.add(body,search,24);
        LinearLayout header=MemitScreens.horizontal(this);TextView title=MemitScreens.text(this,"Мой круг",19,true,MemitScreens.INK);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));TextView count=MemitScreens.text(this,"До 5 друзей бесплатно",13,false,MemitScreens.MUTED);header.addView(count);MemitScreens.add(body,header,22);
        LinearLayout list=MemitScreens.vertical(this);MemitScreens.add(body,list,14);
        MemitScreens.add(list,MemitScreens.text(this,"Загружаем друзей…",14,false,MemitScreens.MUTED),8);
        Button add=MemitScreens.button(this,"＋  Пригласить близкого",true);MemitScreens.add(body,add,24);
        LinearLayout plus=MemitScreens.card(this,0xFFDFEADA);plus.addView(MemitScreens.text(this,"До 5 друзей — бесплатно",15,true,MemitScreens.INK));MemitScreens.add(plus,MemitScreens.text(this,"Нужен круг побольше? Открой memit Plus →",12,false,MemitScreens.INK),4);MemitScreens.add(body,plus,16);plus.setOnClickListener(v->openPlus());
        add.setOnClickListener(v->addFriendInline(search,list,count));
        View screen=MemitScreens.scroll(this,body);page("friends",screen,false);
        AppSettings settings=AppSettings.load(this);if(settings.token.isEmpty()){list.removeAllViews();list.addView(MemitScreens.text(this,"Войдите в аккаунт, чтобы добавить близких.",15,false,MemitScreens.MUTED));add.setOnClickListener(v->openAuth());return;}
        loadFriends(settings,screen,list,count);
    }
    private void loadFriends(AppSettings settings,View screen,LinearLayout list,TextView count){
        contentIo.execute(()->{try{
            ApiClient api=new ApiClient(settings);
            JSONArray accepted=api.list("friends");
            JSONObject requests=api.account("friends/requests",null);
            runOnUiThread(()->{if(!showing("friends",screen))return;
                list.removeAllViews();count.setText(accepted.length()+" из 5 · "+Math.max(0,5-accepted.length())+" места");
                if(accepted.length()==0)MemitScreens.add(list,MemitScreens.text(this,"Твой круг пока пуст. Пригласи близкого по логину.",15,false,MemitScreens.MUTED),8);
                for(int i=0;i<accepted.length();i++)try{addAcceptedFriend(list,settings,accepted.getJSONObject(i));}catch(Exception ignored){}
                JSONArray incoming=requests.optJSONArray("incoming"),outgoing=requests.optJSONArray("outgoing");
                if(incoming!=null&&incoming.length()>0){MemitScreens.add(list,MemitScreens.text(this,"Заявки тебе",18,true,MemitScreens.INK),22);for(int i=0;i<incoming.length();i++)try{addFriendRequest(list,settings,incoming.getJSONObject(i),true);}catch(Exception ignored){}}
                if(outgoing!=null&&outgoing.length()>0){MemitScreens.add(list,MemitScreens.text(this,"Отправленные заявки",18,true,MemitScreens.INK),22);for(int i=0;i<outgoing.length();i++)try{addFriendRequest(list,settings,outgoing.getJSONObject(i),false);}catch(Exception ignored){}}
            });
        }catch(Exception e){runOnUiThread(()->{if(showing("friends",screen)){list.removeAllViews();list.addView(MemitScreens.text(this,ApiClient.readableError(e),14,false,MemitScreens.MUTED));}});}});
    }
    private void addAcceptedFriend(LinearLayout list,AppSettings settings,JSONObject friend) throws Exception {
        LinearLayout row=MemitScreens.horizontal(this);row.setPadding(0,MemitScreens.dp(this,12),0,MemitScreens.dp(this,12));row.addView(MemitScreens.icon(this,R.drawable.ic_friends_figma,36));
        LinearLayout texts=MemitScreens.vertical(this);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1);tp.leftMargin=MemitScreens.dp(this,14);row.addView(texts,tp);
        texts.addView(MemitScreens.text(this,friend.getString("displayName"),16,true,MemitScreens.INK));texts.addView(MemitScreens.text(this,"@"+friend.getString("username"),13,false,MemitScreens.MUTED));
        row.addView(MemitScreens.text(this,"›",28,false,MemitScreens.INK));list.addView(row);row.setOnClickListener(v->selectFriend(settings,friend));
    }
    private void addFriendRequest(LinearLayout list,AppSettings settings,JSONObject request,boolean incoming) throws Exception {
        JSONObject user=request.getJSONObject("user");long id=request.getLong("id");
        LinearLayout card=MemitScreens.card(this,incoming?MemitScreens.LAVENDER:0xFFE9E2DA);
        card.addView(MemitScreens.text(this,user.getString("displayName")+" · @"+user.getString("username"),16,true,MemitScreens.INK));
        MemitScreens.add(card,MemitScreens.text(this,incoming?"Хочет быть в твоём круге":"Ожидает принятия",13,false,MemitScreens.MUTED),6);
        if(incoming){LinearLayout actions=MemitScreens.horizontal(this);MemitScreens.add(card,actions,12);Button accept=MemitScreens.button(this,"Принять",true),decline=MemitScreens.button(this,"Отклонить",false);actions.addView(accept,new LinearLayout.LayoutParams(0,MemitScreens.dp(this,44),1));LinearLayout.LayoutParams dp=new LinearLayout.LayoutParams(0,MemitScreens.dp(this,44),1);dp.leftMargin=MemitScreens.dp(this,8);actions.addView(decline,dp);accept.setOnClickListener(v->answerFriendRequest(settings,id,true));decline.setOnClickListener(v->answerFriendRequest(settings,id,false));}
        MemitScreens.add(list,card,10);
    }
    private void answerFriendRequest(AppSettings settings,long id,boolean accept){settingsIo.execute(()->{try{new ApiClient(settings).account("friends/requests/"+id+(accept?"/accept":"/decline"),new JSONObject());runOnUiThread(this::openFriends);}catch(Exception e){runOnUiThread(()->Toast.makeText(this,ApiClient.readableError(e),Toast.LENGTH_LONG).show());}});}
    private void addFriendInline(EditText search,LinearLayout list,TextView count){String username=search.getText().toString().trim();if(username.isEmpty()){search.setError("Введи логин друга");return;}AppSettings settings=AppSettings.load(this);settingsIo.execute(()->{try{new ApiClient(settings).account("friends",new JSONObject().put("username",username));runOnUiThread(()->{Toast.makeText(this,"Заявка отправлена",Toast.LENGTH_SHORT).show();openFriends();});}catch(Exception e){runOnUiThread(()->search.setError(ApiClient.readableError(e)));}});}
    private void selectFriend(AppSettings settings,JSONObject friend){try{AppSettings selected=new AppSettings(settings.userId,settings.baseUrl.toString(),true,settings.token,settings.name,friend.getInt("id"),friend.getString("displayName"));selected.save(this);render(model.current());openCamera();}catch(Exception e){Toast.makeText(this,"Не удалось выбрать друга",Toast.LENGTH_SHORT).show();}}
    private void openSettings(){
        AppSettings settings=AppSettings.load(this);
        LinearLayout body=MemitScreens.page(this,"Настройки","");
        LinearLayout profile=MemitScreens.card(this,MemitScreens.WHITE);LinearLayout profileRow=MemitScreens.horizontal(this);profileRow.addView(MemitScreens.icon(this,R.drawable.ic_friends_figma,44));LinearLayout profileText=MemitScreens.vertical(this);LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(0,-2,1);pp.leftMargin=MemitScreens.dp(this,14);profileRow.addView(profileText,pp);profileText.addView(MemitScreens.text(this,settings.userName(),18,true,MemitScreens.INK));profileText.addView(MemitScreens.text(this,settings.token.isEmpty()?"Войти в аккаунт":"Аккаунт Memit",13,false,MemitScreens.MUTED));profileRow.addView(MemitScreens.text(this,"›",26,false,MemitScreens.INK));profile.addView(profileRow);MemitScreens.add(body,profile,20);profile.setOnClickListener(v->{if(settings.token.isEmpty())openAuth();else openReward();});
        LinearLayout streak=MemitScreens.card(this,MemitScreens.LAVENDER);LinearLayout streakRow=MemitScreens.horizontal(this);streakRow.addView(MemitScreens.icon(this,R.drawable.smiley_figma,48));LinearLayout streakText=MemitScreens.vertical(this);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.leftMargin=MemitScreens.dp(this,12);streakRow.addView(streakText,sp);streakText.addView(MemitScreens.text(this,"Награда за первый вход",18,true,MemitScreens.INK));streakText.addView(MemitScreens.text(this,"Забери стартовую рамку",13,false,MemitScreens.MUTED));streak.addView(streakRow);MemitScreens.add(body,streak,16);streak.setOnClickListener(v->openReward());
        LinearLayout rows=MemitScreens.card(this,MemitScreens.WHITE);addSettingRow(rows,"Виджет на экране","Настроить ›",()->pinWidget());addSettingRow(rows,"Инвентарь","Открыть ›",()->openInventory());
        LinearLayout saveRow=MemitScreens.horizontal(this);saveRow.setMinimumHeight(MemitScreens.dp(this,56));saveRow.addView(MemitScreens.text(this,"Сохранять мои фото",14,false,MemitScreens.INK),new LinearLayout.LayoutParams(0,-2,1));Switch saveSwitch=new Switch(this);saveSwitch.setChecked(PhotoArchive.enabled(this));saveSwitch.setOnCheckedChangeListener((button,checked)->PhotoArchive.setEnabled(this,checked));saveRow.addView(saveSwitch);rows.addView(saveRow);
        addSettingRow(rows,"Язык приложения","Русский",null);MemitScreens.add(body,rows,22);
        Button plus=MemitScreens.button(this,"memit Plus   ›",true);MemitScreens.add(body,plus,20);plus.setOnClickListener(v->openPlus());
        addSettingRow(body,"Сервер и подключение","›",()->openConnection());
        addSettingRow(body,"О приложении","v. 0.3.0",null);
        if(!settings.token.isEmpty()){Button exit=MemitScreens.button(this,"Выйти из аккаунта",false);MemitScreens.add(body,exit,16);exit.setOnClickListener(v->logout(settings));}
        page("settings",MemitScreens.scroll(this,body),false);
    }
    private void addSettingRow(LinearLayout parent,String label,String value,Runnable action){LinearLayout row=MemitScreens.horizontal(this);row.setMinimumHeight(MemitScreens.dp(this,56));TextView name=MemitScreens.text(this,label,14,false,MemitScreens.INK);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));row.addView(MemitScreens.text(this,value,13,false,MemitScreens.MUTED));MemitScreens.add(parent,row,0);if(action!=null)row.setOnClickListener(v->action.run());}
    private void pinWidget(){AppWidgetManager manager=getSystemService(AppWidgetManager.class);if(!manager.isRequestPinAppWidgetSupported()){Toast.makeText(this,"Открой виджеты рабочего стола и выбери Memit 2×2 или 4×4",Toast.LENGTH_LONG).show();return;}new AlertDialog.Builder(this).setTitle("Размер виджета").setItems(new String[]{"Маленький · 2×2","Большой · 4×4"},(dialog,which)->manager.requestPinAppWidget(new ComponentName(this,which==0?MemitWidget.class:MemitWidgetLarge.class),null,null)).show();}
    private void openInventory(){AppSettings settings=AppSettings.load(this);LinearLayout body=MemitScreens.page(this,"Инвентарь","Твои визуальные элементы");LinearLayout list=MemitScreens.vertical(this);MemitScreens.add(body,list,24);Button back=MemitScreens.button(this,"← В настройки",false);MemitScreens.add(body,back,18);back.setOnClickListener(v->openSettings());page("inventory",MemitScreens.scroll(this,body),true);if(settings.token.isEmpty()){list.addView(MemitScreens.text(this,"Войди в аккаунт, чтобы увидеть инвентарь.",15,false,MemitScreens.MUTED));return;}settingsIo.execute(()->{try{JSONArray items=new ApiClient(settings).list("inventory");runOnUiThread(()->{if(!currentPage.equals("inventory"))return;if(items.length()==0){list.addView(MemitScreens.text(this,"Пока пусто. Забери награду за первый вход.",15,false,MemitScreens.MUTED));Button reward=MemitScreens.button(this,"Забрать награду",true);MemitScreens.add(list,reward,18);reward.setOnClickListener(v->openReward());}else{LinearLayout card=MemitScreens.card(this,MemitScreens.LAVENDER);LinearLayout row=MemitScreens.horizontal(this);row.addView(MemitScreens.icon(this,R.drawable.smiley_figma,48));TextView label=MemitScreens.text(this,"Рамка первого входа",17,true,MemitScreens.INK);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.leftMargin=MemitScreens.dp(this,12);row.addView(label,p);card.addView(row);list.addView(card);}});}catch(Exception e){runOnUiThread(()->list.addView(MemitScreens.text(this,ApiClient.readableError(e),14,false,MemitScreens.MUTED)));}});}
    private void logout(AppSettings settings){settingsIo.execute(()->{try{new ApiClient(settings).logout();}catch(Exception ignored){}});new AppSettings(0,settings.baseUrl.toString(),true,"","",0,"").save(this);WidgetRefreshWorker.enqueue(this,true);openSettings();openAuth();}
    private void openReward(){
        AppSettings settings=AppSettings.load(this);LinearLayout body=MemitScreens.page(this,"Твоя награда","Маленький подарок за первый вход");
        LinearLayout card=MemitScreens.card(this,MemitScreens.LAVENDER);LinearLayout center=MemitScreens.vertical(this);center.setGravity(Gravity.CENTER);center.addView(MemitScreens.icon(this,R.drawable.smiley_figma,72));MemitScreens.add(center,MemitScreens.text(this,"Рамка первого входа",22,true,MemitScreens.INK),16);MemitScreens.add(center,MemitScreens.text(this,"Добавь её к следующему снимку",14,false,MemitScreens.MUTED),8);card.addView(center);MemitScreens.add(body,card,26);
        TextView state=MemitScreens.text(this,"Проверяем инвентарь…",14,false,MemitScreens.MUTED);MemitScreens.add(body,state,22);
        Button claim=MemitScreens.button(this,"Забрать награду",true);MemitScreens.add(body,claim,16);claim.setOnClickListener(v->{if(settings.token.isEmpty()){openAuth();return;}settingsIo.execute(()->{try{new ApiClient(settings).account("reward/claim",new JSONObject());runOnUiThread(()->{state.setText("Рамка добавлена в инвентарь");claim.setEnabled(false);claim.setText("Получено");});}catch(Exception e){runOnUiThread(()->state.setText(ApiClient.readableError(e)));}});});
        Button back=MemitScreens.button(this,"Вернуться",false);MemitScreens.add(body,back,12);back.setOnClickListener(v->openSettings());page("reward",MemitScreens.scroll(this,body),true);
        if(!settings.token.isEmpty())settingsIo.execute(()->{try{JSONArray items=new ApiClient(settings).list("inventory");runOnUiThread(()->{if(currentPage.equals("reward")){state.setText(items.length()>0?"Рамка уже в твоём инвентаре":"Награда ждёт тебя");claim.setEnabled(items.length()==0);if(items.length()>0)claim.setText("Получено");}});}catch(Exception ignored){}});
    }
    private void openPlus(){
        android.app.Dialog dialog=new android.app.Dialog(this);
        LinearLayout body=MemitScreens.vertical(this);body.setPadding(MemitScreens.dp(this,24),MemitScreens.dp(this,10),MemitScreens.dp(this,24),MemitScreens.dp(this,24));
        View handle=new View(this);handle.setBackground(MemitScreens.bg(this,0xFFD8D1C9,4));LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(MemitScreens.dp(this,42),MemitScreens.dp(this,4));hp.gravity=Gravity.CENTER_HORIZONTAL;body.addView(handle,hp);
        TextView close=MemitScreens.text(this,"×",28,true,MemitScreens.INK);close.setGravity(Gravity.CENTER);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(MemitScreens.dp(this,42),MemitScreens.dp(this,42));cp.gravity=Gravity.RIGHT;body.addView(close,cp);close.setOnClickListener(v->dialog.dismiss());
        ImageView smile=MemitScreens.icon(this,R.drawable.smiley_figma,72);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(MemitScreens.dp(this,72),MemitScreens.dp(this,72));ip.gravity=Gravity.CENTER_HORIZONTAL;body.addView(smile,ip);
        TextView title=MemitScreens.text(this,"memit Plus",30,true,MemitScreens.INK);title.setGravity(Gravity.CENTER);MemitScreens.add(body,title,8);
        TextView intro=MemitScreens.text(this,"В круге уже 5 друзей?\nДобавь больше близких с Plus.",15,false,MemitScreens.MUTED);intro.setGravity(Gravity.CENTER);MemitScreens.add(body,intro,14);
        for(String benefit:new String[]{"✧   Все фильтры, шрифты и рамки","♧   Больше мест для близких","▣   Особенный вид твоего виджета"})MemitScreens.add(body,MemitScreens.text(this,benefit,15,false,MemitScreens.INK),22);
        LinearLayout price=MemitScreens.card(this,MemitScreens.WHITE);price.addView(MemitScreens.text(this,"На месяц                         149 ₽",18,true,MemitScreens.INK));MemitScreens.add(price,MemitScreens.text(this,"Пример стоимости",12,false,MemitScreens.MUTED),4);MemitScreens.add(body,price,24);
        Button demo=MemitScreens.button(this,"Открыть демоверсию Plus",true);MemitScreens.add(body,demo,20);demo.setOnClickListener(v->{AppSettings settings=AppSettings.load(this);if(settings.token.isEmpty()){dialog.dismiss();openAuth();return;}settingsIo.execute(()->{try{new ApiClient(settings).account("plus/demo",new JSONObject());runOnUiThread(()->{demo.setText("Демоверсия открыта");demo.setEnabled(false);});}catch(Exception e){runOnUiThread(()->Toast.makeText(this,ApiClient.readableError(e),Toast.LENGTH_LONG).show());}});});
        TextView note=MemitScreens.text(this,"Учебный MVP: оплата демонстрационная.\nДеньги не списываются.",12,false,MemitScreens.MUTED);note.setGravity(Gravity.CENTER);MemitScreens.add(body,note,14);
        TextView later=MemitScreens.text(this,"Не сейчас",14,true,MemitScreens.INK);later.setGravity(Gravity.CENTER);later.setMinHeight(MemitScreens.dp(this,44));MemitScreens.add(body,later,12);later.setOnClickListener(v->dialog.dismiss());
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setBackground(MemitScreens.bg(this,MemitScreens.CREAM,26));scroll.setClipToOutline(true);scroll.addView(body);dialog.setContentView(scroll);dialog.show();android.view.Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawableResource(android.R.color.transparent);window.setGravity(Gravity.BOTTOM);window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.4f);window.setLayout(-1,-2);}
    }
    private void openEditor(){
        CaptureViewModel.State shot=model.current();if(shot.photo==null){openCamera();return;}
        LinearLayout body=MemitScreens.page(this,"Оформи момент","2 / 3 · После снимка");Button back=MemitScreens.button(this,"‹  Назад к камере",false);MemitScreens.add(body,back,16);back.setOnClickListener(v->openCamera());
        ImageView preview=new SquarePhotoView(this);preview.setContentDescription("Фото перед отправкой");preview.setImageBitmap(shot.preview);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);preview.setBackground(MemitScreens.bg(this,MemitScreens.WHITE,20));LinearLayout.LayoutParams previewParams=new LinearLayout.LayoutParams(-1,-2);previewParams.topMargin=MemitScreens.dp(this,18);body.addView(preview,previewParams);
        LinearLayout tabs=MemitScreens.horizontal(this);MemitScreens.add(body,tabs,22);
        LinearLayout filterOptions=MemitScreens.vertical(this),fontOptions=MemitScreens.vertical(this),stickerOptions=MemitScreens.vertical(this);
        LinearLayout[] panels={filterOptions,fontOptions,stickerOptions};String[] tabNames={"Фильтры","Шрифты","Стикеры"};TextView[] tabViews=new TextView[3];
        for(int i=0;i<3;i++){final int selected=i;TextView tab=MemitScreens.text(this,tabNames[i],14,true,MemitScreens.INK);tab.setGravity(Gravity.CENTER);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,MemitScreens.dp(this,52),1);p.rightMargin=MemitScreens.dp(this,8);tabs.addView(tab,p);tabViews[i]=tab;tab.setOnClickListener(v->{for(int j=0;j<3;j++){panels[j].setVisibility(j==selected?View.VISIBLE:View.GONE);tabViews[j].setBackground(MemitScreens.bg(this,j==selected?MemitScreens.YELLOW:MemitScreens.WHITE,18));}});}
        tabViews[0].setBackground(MemitScreens.bg(this,MemitScreens.YELLOW,18));tabViews[1].setBackground(MemitScreens.bg(this,MemitScreens.WHITE,18));tabViews[2].setBackground(MemitScreens.bg(this,MemitScreens.WHITE,18));
        RadioGroup filters=new RadioGroup(this);filters.setOrientation(LinearLayout.HORIZONTAL);int originalId=View.generateViewId(),grayscaleId=View.generateViewId();RadioButton original=new RadioButton(this),gray=new RadioButton(this);original.setId(originalId);original.setText("Оригинал");gray.setId(grayscaleId);gray.setText("Чёрно-белый");filters.addView(original);filters.addView(gray);filters.check(shot.grayscale?grayscaleId:originalId);filters.setOnCheckedChangeListener((group,id)->model.selectFilter(id==grayscaleId));MemitScreens.add(filterOptions,filters,18);MemitScreens.add(body,filterOptions,0);
        MemitScreens.add(fontOptions,MemitScreens.text(this,"Impact · шрифт появится после отправки",15,true,MemitScreens.INK),18);fontOptions.setVisibility(View.GONE);MemitScreens.add(body,fontOptions,0);
        MemitScreens.add(stickerOptions,MemitScreens.text(this,"Стикеры выбираются случайно при отправке",15,true,MemitScreens.INK),18);stickerOptions.setVisibility(View.GONE);MemitScreens.add(body,stickerOptions,0);
        AppSettings settings=AppSettings.load(this);
        LinearLayout recipientCard=MemitScreens.card(this,MemitScreens.WHITE);recipientCard.addView(MemitScreens.text(this,"Кому: "+settings.recipientName(),16,true,MemitScreens.INK));MemitScreens.add(recipientCard,MemitScreens.text(this,"Нажми, чтобы выбрать близкого ›",13,false,MemitScreens.MUTED),4);MemitScreens.add(body,recipientCard,18);recipientCard.setOnClickListener(v->openFriends());
        Button send=MemitScreens.button(this,"Отправить фото",true);MemitScreens.add(body,send,20);send.setOnClickListener(v->{if(settings.friendId==0){openFriends();return;}model.send(AppSettings.load(this));openCamera();});
        page("editor",MemitScreens.scroll(this,body),true);
    }
    private void openAuth(){
        AppSettings current=AppSettings.load(this);if(!current.configured){openConnection();return;}
        LinearLayout body=MemitScreens.page(this,"Твой Memit","Войди или создай аккаунт, чтобы делиться моментами");
        ImageView logo=MemitScreens.icon(this,R.drawable.ic_memit_figma,100);MemitScreens.add(body,logo,24);
        EditText username=new EditText(this);username.setHint("Логин");username.setSingleLine();field(body,username,24);
        EditText name=new EditText(this);name.setHint("Имя (для регистрации)");name.setSingleLine();field(body,name,12);
        EditText password=new EditText(this);password.setHint("Пароль · минимум 8 символов");password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);field(body,password,12);
        TextView feedback=MemitScreens.text(this,"",13,false,MemitScreens.MUTED);MemitScreens.add(body,feedback,12);
        Button login=MemitScreens.button(this,"Войти",true);MemitScreens.add(body,login,20);login.setOnClickListener(v->performAuth(current,username,name,password,feedback,false));
        Button register=MemitScreens.button(this,"Создать аккаунт",false);MemitScreens.add(body,register,10);register.setOnClickListener(v->performAuth(current,username,name,password,feedback,true));
        Button connection=MemitScreens.button(this,"Адрес сервера: "+current.baseUrl.host(),false);MemitScreens.add(body,connection,18);connection.setOnClickListener(v->openConnection());
        page("auth",MemitScreens.scroll(this,body),true);
    }
    private void field(LinearLayout body,EditText input,int margin){input.setPadding(MemitScreens.dp(this,16),0,MemitScreens.dp(this,16),0);input.setBackground(MemitScreens.bg(this,MemitScreens.WHITE,18));input.setMinHeight(MemitScreens.dp(this,56));MemitScreens.add(body,input,margin);}
    private void performAuth(AppSettings current,EditText username,EditText name,EditText password,TextView feedback,boolean register){
        if(username.length()<3||password.length()<8||(register&&name.length()==0)){feedback.setText("Укажи логин, имя и пароль от 8 символов.");return;}
        String login=username.getText().toString().trim(),display=name.getText().toString().trim(),secret=password.getText().toString();feedback.setText("Подключаемся…");
        settingsIo.execute(()->{try{JSONObject body=new JSONObject().put("username",login).put("displayName",display).put("password",secret);JSONObject result=new ApiClient(current).account(register?"auth/register":"auth/login",body);AppSettings saved=new AppSettings(result.getInt("id"),current.baseUrl.toString(),true,result.getString("token"),result.getString("displayName"),0,"");runOnUiThread(()->{saved.save(this);render(model.current());openFriends();});}catch(Exception e){runOnUiThread(()->feedback.setText(ApiClient.readableError(e)));}});
    }
    private void openConnection(){
        AppSettings current=AppSettings.load(this);LinearLayout body=MemitScreens.page(this,"Подключение","Укажи адрес сервера, где встретятся ваши моменты");
        EditText address=new EditText(this);address.setText(current.baseUrl.toString());address.setHint("http://192.168.1.10:8080/");address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);field(body,address,24);
        TextView help=MemitScreens.text(this,"Эмулятор · http://10.0.2.2:8080/\nТелефон по USB · http://127.0.0.1:8080/\nWi-Fi · http://IP-компьютера:8080/",14,false,MemitScreens.MUTED);MemitScreens.add(body,help,18);
        TextView feedback=MemitScreens.text(this,"",13,false,MemitScreens.MUTED);MemitScreens.add(body,feedback,14);
        Button check=MemitScreens.button(this,"Проверить подключение",false);MemitScreens.add(body,check,18);check.setOnClickListener(v->{try{AppSettings draft=new AppSettings(0,address.getText().toString(),true);feedback.setText("Проверяем…");settingsIo.execute(()->{try{new ApiClient(draft).health();runOnUiThread(()->feedback.setText("Сервер доступен"));}catch(Exception e){runOnUiThread(()->feedback.setText(ApiClient.readableError(e)));}});}catch(Exception e){feedback.setText(e.getMessage());}});
        Button save=MemitScreens.button(this,"Сохранить",true);MemitScreens.add(body,save,12);save.setOnClickListener(v->{try{AppSettings draft=new AppSettings(0,address.getText().toString(),true);boolean same=draft.baseUrl.equals(current.baseUrl);AppSettings updated=new AppSettings(same?current.userId:0,draft.baseUrl.toString(),true,same?current.token:"",same?current.name:"",same?current.friendId:0,same?current.friendName:"");updated.save(this);WidgetRefreshWorker.enqueue(this,true);render(model.current());if(updated.token.isEmpty())openAuth();else openSettings();}catch(Exception e){feedback.setText(e.getMessage());}});
        page("connection",MemitScreens.scroll(this,body),true);
    }
    @Override protected void onDestroy() { settingsIo.shutdown();contentIo.shutdown();photoIo.shutdown();thumbnails.evictAll();super.onDestroy(); }
    private boolean hasPermission() { return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; }

    private void startCamera() {
        if (!hasPermission()) return;
        int generation = ++bindGeneration;
        cameraReady = false;
        cameraFailed = false;
        cameraMessage.setText("Включаем камеру…");
        render(model.current());
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            if (isDestroyed() || generation != bindGeneration) return;
            try {
                provider = future.get();
                CameraSelector selector = new CameraSelector.Builder().requireLensFacing(lens).build();
                if (!provider.hasCamera(selector)) {
                    lens = lens == CameraSelector.LENS_FACING_BACK ? CameraSelector.LENS_FACING_FRONT : CameraSelector.LENS_FACING_BACK;
                    selector = new CameraSelector.Builder().requireLensFacing(lens).build();
                }
                Preview preview = new Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_4_3).build();
                preview.setSurfaceProvider(camera.getSurfaceProvider());
                imageCapture = new ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setTargetAspectRatio(AspectRatio.RATIO_4_3).setTargetRotation(camera.getDisplay() == null ? Surface.ROTATION_0 : camera.getDisplay().getRotation()).build();
                provider.unbindAll();
                Camera bound = provider.bindToLifecycle(this, selector, preview, imageCapture);
                bound.getCameraInfo().getCameraState().observe(this, state -> {
                    if (generation != bindGeneration) return;
                    if (state.getError() != null) {
                        cameraFailed = true;
                        cameraReady = false;
                        cameraMessage.setText("Камера недоступна. Закройте другие приложения с камерой и повторите.");
                    } else if (state.getType() == CameraState.Type.OPEN) {
                        cameraReady = true;
                        cameraFailed = false;
                    }
                    render(model.current());
                });
            } catch (Exception e) {
                cameraFailed = true;
                cameraReady = false;
                cameraMessage.setText("Не удалось открыть камеру. Проверьте разрешение и повторите.");
            }
            render(model.current());
        }, ContextCompat.getMainExecutor(this));
    }

    private void capture() {
        if (!cameraReady || imageCapture == null || model.current().busy) return;
        try {
            File output = model.beginCapture();
            if (output == null) return;
            imageCapture.takePicture(new ImageCapture.OutputFileOptions.Builder(output).build(), ContextCompat.getMainExecutor(this), new ImageCapture.OnImageSavedCallback() {
                @Override public void onImageSaved(ImageCapture.OutputFileResults results) { model.captured(output); }
                @Override public void onError(ImageCaptureException error) { model.captureError(); }
            });
        } catch (Exception e) { model.captureError(); }
    }
    private void render(CaptureViewModel.State state) {
        AppSettings settings = AppSettings.load(this);
        recipient.setText(settings.token.isEmpty()?"Войдите в аккаунт":settings.friendId==0?"Добавьте близкого друга":"Для: "+settings.recipientName());
        boolean hasPhoto = state.photo != null;
        recipient.setVisibility(hasPhoto?View.VISIBLE:View.GONE);
        review.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
        review.setImageBitmap(state.preview);
        gate.setVisibility(!hasPhoto && !cameraReady ? View.VISIBLE : View.GONE);
        permissionButton.setText(!hasPermission() ? "Разрешить камеру" : "Повторить");
        permissionButton.setVisibility(!hasPermission() || cameraFailed ? View.VISIBLE : View.GONE);
        status.setText(state.message);
        progress.setVisibility(state.busy ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams actionParams=(LinearLayout.LayoutParams)action.getLayoutParams();
        if(hasPhoto){actionParams.width=0;actionParams.height=MemitScreens.dp(this,56);actionParams.weight=1;action.setBackgroundResource(R.drawable.button_primary);action.setText(state.busy?"Подождите…":"Далее");}
        else{actionParams.width=MemitScreens.dp(this,76);actionParams.height=MemitScreens.dp(this,76);actionParams.weight=0;action.setBackgroundResource(R.drawable.shutter_button);action.setText("");action.setContentDescription("Снять фото");}
        action.setLayoutParams(actionParams);
        ((LinearLayout)action.getParent()).setGravity(hasPhoto?Gravity.NO_GRAVITY:Gravity.CENTER);
        action.setEnabled(!state.busy && (hasPhoto || cameraReady));
        action.setAlpha(action.isEnabled() ? 1f : 0.5f);
        retake.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
        retake.setEnabled(!state.busy);
        settingsButton.setEnabled(!state.busy);
        switchButton.setVisibility(!hasPhoto && cameraReady ? View.VISIBLE : View.GONE);
        switchButton.setEnabled(!state.busy);
    }

}
