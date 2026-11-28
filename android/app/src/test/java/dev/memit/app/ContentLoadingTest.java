package dev.memit.app;

import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import java.util.concurrent.TimeUnit;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class ContentLoadingTest {
    private boolean contains(View view,String text){
        if(view instanceof TextView&&((TextView)view).getText().toString().contains(text))return true;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(contains(group.getChildAt(i),text))return true;}
        return false;
    }

    @Test public void slowPhotoDownloadsDoNotDelayFriendsList() throws Exception {
        MockWebServer server=new MockWebServer();
        server.setDispatcher(new Dispatcher(){
            @Override public MockResponse dispatch(RecordedRequest request){
                String path=request.getPath();
                if(path.startsWith("/api/photos?"))return new MockResponse().setBody("[{\"id\":1,\"senderId\":1,\"imageUrl\":\"/api/photos/1/image\"},{\"id\":2,\"senderId\":1,\"imageUrl\":\"/api/photos/2/image\"},{\"id\":3,\"senderId\":1,\"imageUrl\":\"/api/photos/3/image\"}]");
                if(path.startsWith("/api/photos/")&&path.endsWith("/image"))return new MockResponse().setBody("slow image").setBodyDelay(2,TimeUnit.SECONDS);
                if(path.equals("/api/friends"))return new MockResponse().setBody("[{\"id\":2,\"username\":\"boris\",\"displayName\":\"Борис\"}]");
                if(path.equals("/api/friends/requests"))return new MockResponse().setBody("{\"incoming\":[],\"outgoing\":[]}");
                return new MockResponse().setResponseCode(404);
            }
        });
        server.start();
        MainActivity activity=null;
        try{
            Application app=ApplicationProvider.getApplicationContext();
            new AppSettings(1,server.url("/").toString(),true,"test-token","Аня",2,"Борис").save(app);
            activity=Robolectric.buildActivity(MainActivity.class).create().get();
            activity.findViewById(R.id.nav_gallery).performClick();
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            View panel=activity.findViewById(R.id.screen_panel);
            while(server.getRequestCount()<4&&System.nanoTime()<deadline){Thread.sleep(20);Shadows.shadowOf(Looper.getMainLooper()).idle();}
            assertTrue("Gallery must start image downloads",server.getRequestCount()>=4);
            activity.findViewById(R.id.nav_friends).performClick();
            deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
            while(!contains(panel,"@boris")&&System.nanoTime()<deadline){Thread.sleep(20);Shadows.shadowOf(Looper.getMainLooper()).idle();}
            assertTrue("Friends should load while images are downloading",contains(panel,"@boris"));
        }finally{if(activity!=null)activity.onDestroy();server.shutdown();}
    }
    @Test public void friendsPageShowsIncomingAndOutgoingRequests() throws Exception {
        MockWebServer server=new MockWebServer();server.start();MainActivity activity=null;
        try{
            server.enqueue(new MockResponse().setBody("[]"));
            server.enqueue(new MockResponse().setBody("{\"incoming\":[{\"id\":4,\"user\":{\"id\":2,\"username\":\"anya\",\"displayName\":\"Аня\"}}],\"outgoing\":[{\"id\":5,\"user\":{\"id\":3,\"username\":\"maxim\",\"displayName\":\"Максим\"}}]}"));
            Application app=ApplicationProvider.getApplicationContext();
            new AppSettings(1,server.url("/").toString(),true,"test-token","Я",0,"").save(app);
            activity=Robolectric.buildActivity(MainActivity.class).create().get();
            activity.findViewById(R.id.nav_friends).performClick();View panel=activity.findViewById(R.id.screen_panel);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while(!contains(panel,"Ожидает принятия")&&System.nanoTime()<deadline){Thread.sleep(20);Shadows.shadowOf(Looper.getMainLooper()).idle();}
            assertTrue(contains(panel,"Принять"));assertTrue(contains(panel,"Отклонить"));assertTrue(contains(panel,"Ожидает принятия"));
        }finally{if(activity!=null)activity.onDestroy();server.shutdown();}
    }
}
