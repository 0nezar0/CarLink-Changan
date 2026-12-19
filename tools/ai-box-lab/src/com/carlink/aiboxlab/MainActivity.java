package com.carlink.aiboxlab;

import android.app.Activity;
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
    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (PERMISSION.equals(intent.getAction())) {
                UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                append("Permission result: " + (device == null ? "no device" : id(device)) +
                    " granted=" + intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false));
                refresh(false);
            } else {
                append("USB event: " + intent.getAction());
                refresh(true);
            }
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        manager = (UsbManager) getSystemService(USB_SERVICE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 12, 20, 12);
        TextView title = new TextView(this);
        title.setText("CarLink AI Box Lab 0.2");
        title.setTextSize(23);
        root.addView(title);
        TextView help = new TextView(this);
        help.setText("أوقف اتصال CarLink أولاً. افصل القطعة ثم اضغط فحص، وصلها واضغط فحص مرة أخرى. اختر الجهاز واطلب الإذن ثم اختبر AOA. لا يغير هذا الفحص وضع USB.");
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
        append("CarLink AI Box Lab 0.2; Android API " + Build.VERSION.SDK_INT + "; USB serials and device addresses omitted.");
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
        report.append(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date())).append(" ").append(line).append("\n");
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
                " permission=" + manager.hasPermission(d) + " configurations=" + d.getConfigurationCount());
            for(int c=0;c<d.getConfigurationCount();c++) {
                UsbConfiguration cfg = d.getConfiguration(c);
                append(" config=" + cfg.getId() + " interfaces=" + cfg.getInterfaceCount() + " maxPowerMa=" + cfg.getMaxPower());
                for(int i=0;i<cfg.getInterfaceCount();i++) {
                    UsbInterface f=cfg.getInterface(i);
                    append("  interface=" + f.getId() + "." + f.getAlternateSetting() + " class=" + f.getInterfaceClass() + "/" + f.getInterfaceSubclass() + "/" + f.getInterfaceProtocol());
                    for(int j=0;j<f.getEndpointCount();j++) {
                        UsbEndpoint e=f.getEndpoint(j);
                        append(String.format(Locale.US,"   endpoint=0x%02x direction=%s type=%d maxPacket=%d",e.getAddress(),e.getDirection()==UsbConstants.USB_DIR_IN?"IN":"OUT",e.getType(),e.getMaxPacketSize()));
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
            UsbDeviceConnection conn=null;
            try {
                conn=manager.openDevice(d);
                if(conn==null) result="openDevice returned null";
                else {
                    byte[] reply=new byte[2];
                    int n=conn.controlTransfer(0xc0,51,0,0,reply,reply.length,1500);
                    result=n==2?"GET_PROTOCOL success; version="+((reply[0]&255)|((reply[1]&255)<<8)):"GET_PROTOCOL returned "+n+"; unsupported or timeout";
                }
            } catch(Exception e){result="Probe failed: "+e.getClass().getSimpleName();}
            finally {if(conn!=null) conn.close();}
            final String message=result;
            runOnUiThread(() -> {busy=false;append(id(d)+" "+message);});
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
    @Override protected void onDestroy(){unregisterReceiver(events);super.onDestroy();}
}