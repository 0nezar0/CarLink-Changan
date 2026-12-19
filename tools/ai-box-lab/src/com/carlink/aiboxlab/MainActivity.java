package com.carlink.aiboxlab;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.content.pm.PackageManager;
import android.util.DisplayMetrics;
import java.net.*;
import java.security.SecureRandom;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;
import android.app.PendingIntent;
import android.content.*;
import android.hardware.usb.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

public final class MainActivity extends Activity {
    private static final String PERMISSION = "com.carlink.aiboxlab.USB_PERMISSION";
    private final StringBuilder report = new StringBuilder();
    private UsbManager manager;
    private Spinner devices;
    private TextView output;
    private ArrayList<UsbDevice> current = new ArrayList<>();
    private boolean busy;
    private static final int LIMIT = 256 * 1024;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final long start = SystemClock.elapsedRealtime();
    private String lastFingerprint = "";
    private volatile ServerSocket qrServer;
    private volatile int qrGeneration;
    private final Runnable flushLog = () -> persist();
    private final Runnable monitor = new Runnable() { public void run() {
        try { if (manager != null && !fingerprint().equals(lastFingerprint)) { append("USB inventory change detected by monitor"); refresh(true); } }
        catch (Exception e) { append("Monitor error: " + e.getClass().getSimpleName()); }
        handler.postDelayed(this, 1000);
    }};
    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (PERMISSION.equals(intent.getAction())) {
                UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                append("Permission result: " + (device == null ? "no device" : id(device)) +
                    " granted=" + intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false));
                refresh(false);
            } else {
                UsbDevice d = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                append("USB event: " + intent.getAction() + " device=" + (d == null ? "unknown" : id(d)));
                refresh(true);
            }
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        manager = (UsbManager) getSystemService(USB_SERVICE);
        restoreReport();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 12, 20, 12);
        TextView title = new TextView(this);
        title.setText("CarLink AI Box Lab 0.3");
        title.setTextSize(23);
        root.addView(title);
        TextView help = new TextView(this);
        help.setText("السجل الشامل يعمل تلقائياً. أوقف اتصال CarLink، وافصل القطعة ثم وصلها. اخترها واطلب الإذن ثم اختبر AOA للحصول على تفاصيل الاتصال. الفحص لا يغير وضع USB.");
        help.setTextSize(16);
        root.addView(help);
        devices = new Spinner(this);
        root.addView(devices);
        LinearLayout actions = new LinearLayout(this);
        root.addView(actions);
        button(actions, "فحص USB", () -> refresh(true));
        button(actions, "إذن USB", this::permission);
        button(actions, "اختبار AOA", this::probe);
        LinearLayout export = new LinearLayout(this);
        root.addView(export);
        button(export, "نسخ التقرير", () -> {
            ClipboardManager cb = (ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            cb.setPrimaryClip(ClipData.newPlainText("USB report", report.toString()));
            Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show();
        });
        button(export, "حفظ التقرير", () -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.setType("text/plain");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.putExtra(Intent.EXTRA_TITLE, "CarLink-AI-Box-USB.txt");
            try { startActivityForResult(intent, 7); } catch (ActivityNotFoundException e) {
                append("No document picker; use Copy or Share.");
            }
        });
        button(export, "مشاركة", () -> {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TEXT, report.toString());
            startActivity(Intent.createChooser(intent, "مشاركة التقرير"));
        });
        LinearLayout comprehensive = new LinearLayout(this);
        root.addView(comprehensive);
        button(comprehensive, "السجل الشامل (QR)", this::showQr);
        button(comprehensive, "بداية اختبار جديد", this::clearReport);
        ScrollView scroll = new ScrollView(this);
        output = new TextView(this);
        output.setTextIsSelectable(true);
        output.setTypeface(android.graphics.Typeface.MONOSPACE);
        output.setTextSize(14);
        scroll.addView(output);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        IntentFilter filter = new IntentFilter(PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(events, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(events, filter);
        append("=== CarLink AI Box Lab 0.3 | comprehensive logging enabled ===");
        DisplayMetrics dm = getResources().getDisplayMetrics();
        append("Android=" + text(Build.VERSION.RELEASE) + " API=" + Build.VERSION.SDK_INT + " device=" + text(Build.MANUFACTURER) + "/" + text(Build.MODEL) + " ABIs=" + Arrays.toString(Build.SUPPORTED_ABIS) + " display=" + dm.widthPixels + "x" + dm.heightPixels + " USB_HOST=" + getPackageManager().hasSystemFeature(PackageManager.FEATURE_USB_HOST));
        append("Scope: own USB diagnostics; serial numbers, USB paths and network addresses omitted.");
        refresh(true);
    }
    private void button(LinearLayout row, String label, Runnable task) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> task.run());
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
    }
    private void append(String line) {
        if (isDestroyed()) return;
        report.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date())).append(" +").append(SystemClock.elapsedRealtime()-start).append("ms ").append(line).append("\n");
        if (report.length() > LIMIT) { int cut = report.indexOf("\n", report.length()-LIMIT+100); if(cut >= 0) report.delete(0,cut+1); report.insert(0,"[Older entries truncated; bounded log]\n"); }
        handler.removeCallbacks(flushLog);handler.postDelayed(flushLog,150);
        if (output != null) output.setText(report.toString());
    }
    private static String id(UsbDevice d) {
        return String.format(Locale.US, "%04x:%04x", d.getVendorId(), d.getProductId());
    }
    private String text(String s) {
        return s == null ? "(unavailable)" : s.replaceAll("[\\r\\n\\t]", " ");
    }
    private void refresh(boolean dump) {
        if (manager == null) { append("USB host manager unavailable"); return; }
        lastFingerprint = fingerprint();
        UsbDevice prior = selected();
        current = new ArrayList<>(manager.getDeviceList().values());
        Collections.sort(current, (a, b) -> Integer.compare(a.getDeviceId(), b.getDeviceId()));
        ArrayList<String> labels = new ArrayList<>();
        int selection = 0;
        for (int n=0;n<current.size();n++) {
            UsbDevice d = current.get(n);
            labels.add(id(d) + " #" + (n+1) + " " + text(d.getProductName()));
            if (prior != null && d.getDeviceName().equals(prior.getDeviceName())) selection=n;
        }
        devices.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
        if (!current.isEmpty()) devices.setSelection(selection);
        if (!dump) return;
        append("=== USB snapshot: " + current.size() + " device(s) ===");
        for (UsbDevice d : current) {
            append(id(d) + " manufacturer=" + text(d.getManufacturerName()) + " product=" + text(d.getProductName()) +
                " class=" + d.getDeviceClass() + "/" + d.getDeviceSubclass() + "/" + d.getDeviceProtocol() +
                " permission=" + manager.hasPermission(d) + " usbVersion=" + (Build.VERSION.SDK_INT >= 23 ? text(d.getVersion()) : "(API unavailable)") + " configurations=" + d.getConfigurationCount());
            for(int c=0;c<d.getConfigurationCount();c++) {
                UsbConfiguration cfg = d.getConfiguration(c);
                append(" config=" + cfg.getId() + " interfaces=" + cfg.getInterfaceCount() + " maxPowerMa=" + cfg.getMaxPower() + " selfPowered=" + cfg.isSelfPowered() + " remoteWakeup=" + cfg.isRemoteWakeup());
                for(int i=0;i<cfg.getInterfaceCount();i++) {
                    UsbInterface f=cfg.getInterface(i);
                    append("  interface=" + f.getId() + "." + f.getAlternateSetting() + " class=" + f.getInterfaceClass() + "/" + f.getInterfaceSubclass() + "/" + f.getInterfaceProtocol());
                    for(int j=0;j<f.getEndpointCount();j++) {
                        UsbEndpoint e=f.getEndpoint(j);
                        append(String.format(Locale.US,"   endpoint=0x%02x direction=%s type=%d maxPacket=%d interval=%d attributes=0x%02x",e.getAddress(),e.getDirection()==UsbConstants.USB_DIR_IN?"IN":"OUT",e.getType(),e.getMaxPacketSize(),e.getInterval(),e.getAttributes()));
                    }
                }
            }
        }
    }
    private UsbDevice selected() {
        if (devices == null) return null;
        int i=devices.getSelectedItemPosition();
        return i>=0 && i<current.size()?current.get(i):null;
    }
    private void permission() {
        UsbDevice d=selected();
        if(d==null){append("No selected USB device");return;}
        if(manager.hasPermission(d)){append(id(d)+" permission already granted");return;}
        int flags=PendingIntent.FLAG_UPDATE_CURRENT;
        if(Build.VERSION.SDK_INT>=31) flags|=PendingIntent.FLAG_MUTABLE;
        Intent request=new Intent(PERMISSION).setPackage(getPackageName());
        append("Requesting USB permission for "+id(d));
        try { manager.requestPermission(d,PendingIntent.getBroadcast(this,d.getDeviceId(),request,flags)); }
        catch(Exception e){append("Permission request failed: "+e.getClass().getSimpleName());}
    }
    private void probe() {
        UsbDevice d=selected();
        if(d==null){append("No selected USB device");return;}
        if(!manager.hasPermission(d)){append("Grant permission first");return;}
        if(busy){append("Probe already running");return;}
        busy=true;
        append("AOA GET_PROTOCOL (read only) for "+id(d));
        new Thread(() -> {
            String result;
            String details="";
            long began=SystemClock.elapsedRealtime();
            UsbDeviceConnection conn=null;
            try {
                conn=manager.openDevice(d);
                if(conn==null) result="openDevice returned null";
                else {
                    byte[] raw=conn.getRawDescriptors();
                    details += "openDevice success; descriptor bytes=" + (raw==null?0:raw.length) + "\n" + descriptorSummary(raw);
                    byte[] cfg=new byte[1];
                    int cfgResult=conn.controlTransfer(0x80,8,0,0,cfg,1,1500);
                    details += "GET_CONFIGURATION result="+cfgResult+(cfgResult==1?" active="+(cfg[0]&255):"")+"\n";
                    byte[] reply=new byte[2];
                    int n=conn.controlTransfer(0xc0,51,0,0,reply,reply.length,1500);
                    result=n==2?"GET_PROTOCOL success; version="+((reply[0]&255)|((reply[1]&255)<<8)):"GET_PROTOCOL returned "+n+"; unsupported or timeout";
                }
            } catch(Exception e){result="Probe failed: "+e.getClass().getSimpleName();}
            finally {if(conn!=null) conn.close();}
            final String message=details+result+"; elapsedMs="+(SystemClock.elapsedRealtime()-began)+"; connection closed";
            runOnUiThread(() -> {busy=false;for(String line:message.split("\\n"))append(id(d)+" "+line);refresh(true);});
        }).start();
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=7||result!=RESULT_OK||data==null||data.getData()==null)return;
        try(OutputStream out=getContentResolver().openOutputStream(data.getData())){
            if(out==null)throw new IOException();
            out.write(report.toString().getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this,"تم حفظ التقرير",Toast.LENGTH_SHORT).show();
        }catch(IOException|SecurityException e){append("Save failed: "+e.getClass().getSimpleName());}
    }
    private static String descriptorSummary(byte[] raw) {
        if(raw==null)return "";
        StringBuilder result=new StringBuilder();
        for(int i=0;i+1<raw.length && i<4096;){
            int n=raw[i]&255, type=raw[i+1]&255;
            if(n<2||i+n>raw.length){result.append("descriptor malformed at offset ").append(i).append('\n');break;}
            result.append("descriptor type=").append(type).append(" length=").append(n);
            if(type==1||type==2||type==4||type==5){
                result.append(" standard hex=");
                for(int j=0;j<n;j++){
                    // USB device descriptor's serial string index is omitted; no string requests.
                    result.append(type==1&&j==16?"**":String.format(Locale.US,"%02x",raw[i+j]&255));
                }
            } else result.append(" opaque descriptor bytes omitted");
            result.append('\n');i+=n;
        }
        return result.toString();
    }
    private String fingerprint() {
        ArrayList<String> keys = new ArrayList<>();
        for (UsbDevice d:manager.getDeviceList().values()) keys.add(d.getDeviceName()+":"+id(d)+":"+manager.hasPermission(d));
        Collections.sort(keys); return keys.toString();
    }
    private File logFile() { return new File(getFilesDir(),"comprehensive.txt"); }
    private void restoreReport() {
        File f=logFile();
        try (FileInputStream in=new android.util.AtomicFile(f).openRead(); ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buf=new byte[4096]; int n;
            while((n=in.read(buf))!=-1 && bytes.size()<LIMIT*4)bytes.write(buf,0,n);
            report.append(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
        }catch(FileNotFoundException e){/* first launch */}catch(IOException e){report.append("Previous log could not be restored.\n");}
    }
    private void persist() {
        android.util.AtomicFile file=new android.util.AtomicFile(logFile());
        FileOutputStream stream=null;
        try {stream=file.startWrite();stream.write(report.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(stream);}
        catch(IOException e){if(stream!=null)file.failWrite(stream);}
    }
    private void clearReport() {
        new AlertDialog.Builder(this).setMessage("حذف السجل السابق وبدء اختبار جديد؟")
            .setNegativeButton("إلغاء",null).setPositiveButton("بدء",(d,w)->{
                report.setLength(0);append("=== New test; comprehensive logging enabled ===");refresh(true);
            }).show();
    }
    private InetAddress localAddress() throws IOException {
        Enumeration<NetworkInterface> interfaces=NetworkInterface.getNetworkInterfaces();
        while(interfaces!=null&&interfaces.hasMoreElements()){
            NetworkInterface ni=interfaces.nextElement();
            if(!ni.isUp()||ni.isLoopback())continue;
            String name=ni.getName();
            if(!(name.startsWith("wlan")||name.startsWith("eth")||name.startsWith("ap")||name.startsWith("wifi")||name.startsWith("en")))continue;
            Enumeration<InetAddress> addresses=ni.getInetAddresses();
            while(addresses.hasMoreElements()){
                InetAddress addr=addresses.nextElement();
                if(addr instanceof Inet4Address && addr.isSiteLocalAddress())return addr;
            }
        }
        throw new IOException("No LAN IPv4");
    }
    private void showQr() {
        stopQr();
        refresh(true);
        final int generation=qrGeneration;
        new Thread(()->prepareQr(generation)).start();
    }
    private void prepareQr(int generation) {
        try {
            InetAddress address=localAddress();
            ServerSocket server=new ServerSocket();
            server.bind(new InetSocketAddress(address,0));
            server.setSoTimeout(1000);
            synchronized(this){if(qrGeneration!=generation){server.close();return;}qrServer=server;}
            byte[] nonce=new byte[16];new SecureRandom().nextBytes(nonce);
            StringBuilder token=new StringBuilder();
            for(byte b:nonce)token.append(String.format(Locale.US,"%02x",b&255));
            String path="/"+token+"/CarLink-AI-Box-USB.txt";
            String url="http://"+address.getHostAddress()+":"+server.getLocalPort()+path;
            runOnUiThread(()->displayQr(server,path,url));
        }catch(Exception e){runOnUiThread(()->{if(qrGeneration==generation)qrError(e);});}
    }
    private void displayQr(ServerSocket server,String path,String url){
        if(isFinishing()||isDestroyed()||qrServer!=server||server.isClosed()){try{server.close();}catch(IOException ignored){}return;}
        try{
            byte[] payload=report.toString().getBytes(StandardCharsets.UTF_8);
            BitMatrix matrix=new QRCodeWriter().encode(url,BarcodeFormat.QR_CODE,360,360);
            Bitmap image=Bitmap.createBitmap(360,360,Bitmap.Config.ARGB_8888);
            int[] pixels=new int[360*360];
            for(int y=0;y<360;y++)for(int x=0;x<360;x++)pixels[y*360+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
            image.setPixels(pixels,0,360,0,0,360,360);
            LinearLayout contents=new LinearLayout(this);contents.setOrientation(LinearLayout.VERTICAL);
            TextView instructions=new TextView(this);instructions.setText("اتصل بنفس شبكة الشاشة وامسح الباركود. الرابط صالح لدقيقتين فقط.");
            contents.addView(instructions);
            ImageView qr=new ImageView(this);qr.setImageBitmap(image);qr.setAdjustViewBounds(true);contents.addView(qr,new LinearLayout.LayoutParams(-1,dp(225)));
            TextView link=new TextView(this);link.setText(url);link.setTextIsSelectable(true);contents.addView(link);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("تحميل السجل الشامل").setView(contents).setPositiveButton("إغلاق",null).create();
            dialog.setOnDismissListener(d->stopQr());dialog.show();
            new Thread(()->serve(server,path,payload)).start();
            handler.postDelayed(()->{if(qrServer==server){stopQr();if(dialog.isShowing())dialog.dismiss();}},120000);
        }catch(Exception e){qrError(e);}
    }
    private void qrError(Exception e){stopQr();append("QR unavailable: "+e.getClass().getSimpleName());Toast.makeText(this,"تعذر فتح رابط الشبكة، استخدم حفظ التقرير",Toast.LENGTH_LONG).show();}
    private int dp(int value){return (int)(getResources().getDisplayMetrics().density*value);}
    private void serve(ServerSocket server,String path,byte[] payload) {
        long deadline=SystemClock.elapsedRealtime()+120000;
        try{
            while(!server.isClosed()&&SystemClock.elapsedRealtime()<deadline){
                try(Socket client=server.accept()){
                    client.setSoTimeout(1500);
                    InputStream in=client.getInputStream();
                    ByteArrayOutputStream line=new ByteArrayOutputStream();int b;
                    while(line.size()<2048&&(b=in.read())!=-1&&b!='\n')if(b!='\r')line.write(b);
                    String first=new String(line.toByteArray(),StandardCharsets.US_ASCII);
                    boolean ok=first.equals("GET "+path+" HTTP/1.1")||first.equals("GET "+path+" HTTP/1.0");
                    OutputStream out=client.getOutputStream();
                    if(ok){
                        out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Disposition: attachment; filename=CarLink-AI-Box-USB.txt\r\nCache-Control: no-store\r\nContent-Length: "+payload.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(payload);
                    }else out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));out.flush();
                }catch(SocketTimeoutException e){}catch(IOException e){if(server.isClosed())break;}
            }
        }finally{try{server.close();}catch(IOException ignored){}}
    }
    private synchronized void stopQr(){qrGeneration++;ServerSocket s=qrServer;qrServer=null;if(s!=null)try{s.close();}catch(IOException ignored){}}
    @Override protected void onResume(){super.onResume();handler.removeCallbacks(monitor);handler.post(monitor);}
    @Override protected void onPause(){handler.removeCallbacks(monitor);handler.removeCallbacks(flushLog);persist();stopQr();super.onPause();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);persist();stopQr();unregisterReceiver(events);super.onDestroy();}
}