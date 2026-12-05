package com.mayaultron.assistant;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "OverlayPlugin")
public class OverlayPlugin extends Plugin {
    @PluginMethod
    public void saveConfig(PluginCall call) {
        String key = call.getString("geminiKey", "");
        SharedPreferences prefs = getContext().getSharedPreferences("maya_ultron_prefs", android.content.Context.MODE_PRIVATE);
        prefs.edit().putString("geminiKey", key).apply();
        call.resolve();
    }

    @PluginMethod
    public void startFloatingCore(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(getContext())) {
            Intent intent = new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getContext().getPackageName())
            );
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            JSObject ret = new JSObject();
            ret.put("granted", false);
            call.resolve(ret);
            return;
        }
        if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (getActivity() != null) {
                getActivity().requestPermissions(new String[]{ Manifest.permission.RECORD_AUDIO }, 1001);
            }
        }
        Intent svc = new Intent(getContext(), FloatingCoreService.class);
        ContextCompat.startForegroundService(getContext(), svc);
        JSObject ret = new JSObject();
        ret.put("granted", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void stopFloatingCore(PluginCall call) {
        Intent svc = new Intent(getContext(), FloatingCoreService.class);
        getContext().stopService(svc);
        call.resolve();
    }
}
