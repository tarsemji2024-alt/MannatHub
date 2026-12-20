package com.mannatcommunication.hub;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Read-only history and detailed attempt report. */
public class SendDiagnosticsActivity extends Activity {
    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 8301);
        String id = getIntent().getStringExtra(SendDiagnostics.EXTRA_REPORT_ID);
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(16),dp(14),dp(16),dp(16)); page.setBackgroundColor(Color.rgb(245,247,251));
        TextView head = new TextView(this); head.setText("WhatsApp Diagnostic Reports"); head.setTextSize(21); head.setTypeface(null,1); head.setTextColor(Color.rgb(25,35,55)); page.addView(head);
        ScrollView scroll = new ScrollView(this); LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(0,dp(12),0,0); scroll.addView(body); page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if (id != null) addReport(body,id); else {
            String[] ids = SendDiagnostics.ids(this);
            if (ids.length == 0) addText(body,"अभी कोई WhatsApp diagnostic report उपलब्ध नहीं है।",16,Color.DKGRAY);
            for (String rid : ids) addReport(body,rid);
        }
        setContentView(page);
    }
    private void addReport(LinearLayout body,String id) {
        try {
            JSONObject r = new JSONObject(SendDiagnostics.report(this,id));
            if (r.length()==0) return;
            addText(body,r.optString("source")+"  |  "+r.optString("number")+"  |  "+r.optString("status"),17,Color.rgb(30,50,80));
            addText(body,"Report ID: "+id,11,Color.GRAY);
            JSONArray a=r.optJSONArray("events");
            if(a!=null) for(int i=0;i<a.length();i++) {
                JSONObject e=a.getJSONObject(i); String st=e.optString("status");
                int color="FAIL".equals(st)?0xFFB42318:("SUCCESS".equals(st)?0xFF16803C:0xFF475467);
                String time=new SimpleDateFormat("dd MMM, HH:mm:ss",Locale.getDefault()).format(new Date(e.optLong("time")));
                addText(body,("FAIL".equals(st)?"✖ ":("SUCCESS".equals(st)?"✓ ":"• "))+e.optString("step")+"  ["+st+"]\n"+time+"\n"+e.optString("detail"),14,color);
            }
            addText(body,"────────────────────────",12,Color.LTGRAY);
        } catch(Exception e) { addText(body,"रिपोर्ट पढ़ने में त्रुटि: "+e.getMessage(),14,Color.RED); }
    }
    private void addText(LinearLayout parent,String s,int size,int color) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setPadding(dp(10),dp(8),dp(10),dp(8)); t.setGravity(Gravity.START); parent.addView(t);
    }
}
