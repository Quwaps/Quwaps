package tr.akillikurye;
import android.app.*;import android.content.*;import android.content.pm.ServiceInfo;import android.graphics.*;import android.hardware.display.*;import android.media.*;import android.media.projection.*;import android.os.*;import com.google.mlkit.vision.common.InputImage;import com.google.mlkit.vision.text.*;import com.google.mlkit.vision.text.latin.TextRecognizerOptions;import java.util.*;
public class ScanService extends Service {
 MediaProjection projection; ImageReader reader; VirtualDisplay display; Handler h=new Handler(Looper.getMainLooper()); TextRecognizer ocr; boolean busy=false; long last=0;
 public IBinder onBind(Intent i){return null;}
 public int onStartCommand(Intent i,int f,int id){if(i==null||"stop".equals(i.getAction())){stopSelf();return START_NOT_STICKY;} if(projection!=null)return START_NOT_STICKY;
 NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("scan","Ekran tarama",NotificationManager.IMPORTANCE_LOW));
 PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,ScanService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
 Notification notification=new Notification.Builder(this,"scan").setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("Adres taraması açık").setContentText("Yalnızca Aras durak listesini gösterin").addAction(new Notification.Action.Builder(null,"Durdur",stop).build()).build();
 if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.Q)startForeground(1,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);else startForeground(1,notification);
 try {projection=getSystemService(MediaProjectionManager.class).getMediaProjection(i.getIntExtra("code",0),i.getParcelableExtra("data"));projection.registerCallback(new MediaProjection.Callback(){public void onStop(){stopSelf();}},h);
 android.util.DisplayMetrics m=getResources().getDisplayMetrics();int w=m.widthPixels, ht=m.heightPixels;reader=ImageReader.newInstance(w,ht,PixelFormat.RGBA_8888,2);ocr=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
 reader.setOnImageAvailableListener(r->{try(Image im=r.acquireLatestImage()){if(im==null||busy||SystemClock.elapsedRealtime()-last<1800)return;last=SystemClock.elapsedRealtime();Image.Plane p=im.getPlanes()[0];Bitmap wide=Bitmap.createBitmap(p.getRowStride()/p.getPixelStride(),ht,Bitmap.Config.ARGB_8888);wide.copyPixelsFromBuffer(p.getBuffer());Bitmap b=Bitmap.createBitmap(wide,0,0,w,ht);if(b!=wide)wide.recycle();busy=true;ocr.process(InputImage.fromBitmap(b,0)).addOnSuccessListener(this::save).addOnCompleteListener(t->{busy=false;b.recycle();});}},h);
 display=projection.createVirtualDisplay("Kurye",w,ht,m.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,h);
 }catch(Exception e){stopSelf();}return START_NOT_STICKY;}
 void save(Text text){if(text.getText().isEmpty())return;try{DeliveryStore.merge(this,StopParser.parse(text));}catch(RuntimeException e){android.util.Log.e("AkilliKurye","OCR sonuçları kaydedilemedi",e);}}
 public void onDestroy(){if(display!=null)display.release();if(reader!=null)reader.close();if(projection!=null)projection.stop();if(ocr!=null)ocr.close();super.onDestroy();}
}
