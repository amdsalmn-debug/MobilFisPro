package tr.projeindir.fis;
import android.app.*; import android.os.*; import android.widget.*; import android.view.*; import org.json.*; import java.net.*; import javax.net.ssl.HttpsURLConnection; import java.io.*;
public class MainActivity extends Activity {
 LinearLayout root; String token="";
 public void onCreate(Bundle b){super.onCreate(b); login();}
 void page(){root=new LinearLayout(this);root.setOrientation(1);root.setPadding(24,48,24,24);ScrollView s=new ScrollView(this);s.addView(root);setContentView(s);}
 void label(String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(18);root.addView(t);}
 EditText field(String hint){EditText e=new EditText(this);e.setHint(hint);root.addView(e);return e;}
 void button(String s,Runnable r){Button b=new Button(this);b.setText(s);root.addView(b);b.setOnClickListener(v->r.run());}
 JSONObject obj(String... a){JSONObject j=new JSONObject();try{for(int i=0;i<a.length;i+=2)j.put(a[i],a[i+1]);}catch(Exception e){throw new IllegalArgumentException(e);}return j;}
 interface Done{void run(JSONObject j)throws Exception;}
 void request(JSONObject j,Done done){new Thread(()->{try{HttpsURLConnection c=(HttpsURLConnection)new URL("https://projeindir.com.tr/fs/api.php").openConnection();c.setConnectTimeout(15000);c.setReadTimeout(15000);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream o=c.getOutputStream()){o.write(j.toString().getBytes("UTF-8"));}int status=c.getResponseCode();if(status!=200){c.disconnect();throw new IOException("HTTP "+status);}ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}c.disconnect();JSONObject result=new JSONObject(out.toString("UTF-8"));runOnUiThread(()->{try{done.run(result);}catch(Exception e){error(e);}});}catch(Exception e){runOnUiThread(()->error(e));}}).start();}
 void error(Exception e){new AlertDialog.Builder(this).setMessage("İşlem başarısız: "+e.getMessage()).setPositiveButton("Tamam",null).show();}
 void login(){page();label("Mobil Fiş Pro");EditText u=field("Kullanıcı adı"),p=field("Şifre");p.setInputType(129);button("Giriş",()->request(obj("action","login","username",u.getText().toString(),"password",p.getText().toString()),j->{token=j.getString("token");companies();}));}
 void companies(){request(obj("action","companies","token",token),j->{page();label("Şirketler");button("Yenile",()->companies());button("Çıkış",()->{token="";login();});JSONArray a=j.getJSONArray("companies");for(int i=0;i<a.length();i++){JSONObject co=a.getJSONObject(i);label(co.optString("name"));}});}
}
