package com.mayaultron.assistant;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.List;
import java.util.Locale;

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
    public void getInstalledApps(PluginCall call) {
        PackageManager pm = getContext().getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);
        JSArray arr = new JSArray();
        for (ResolveInfo ri : apps) {
            JSObject obj = new JSObject();
            obj.put("name", ri.loadLabel(pm).toString());
            obj.put("pkg", ri.activityInfo.packageName);
            arr.put(obj);
        }
        JSObject ret = new JSObject();
        ret.put("apps", arr);
        call.resolve(ret);
    }

    @PluginMethod
    public void launchAppByName(PluginCall call) {
        String query = call.getString("appName", "").toLowerCase(Locale.ROOT).trim();
        PackageManager pm = getContext().getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);
        String foundPkg = null;
        String foundName = null;
        for (ResolveInfo ri : apps) {
            String label = ri.loadLabel(pm).toString();
            String lowerLabel = label.toLowerCase(Locale.ROOT);
            if (lowerLabel.equals(query) || lowerLabel.contains(query) || query.contains(lowerLabel)) {
                foundPkg = ri.activityInfo.packageName;
                foundName = label;
                break;
            }
        }
        JSObject ret = new JSObject();
        if (foundPkg != null) {
            Intent launch = pm.getLaunchIntentForPackage(foundPkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(launch);
                ret.put("launched", true);
                ret.put("name", foundName);
                call.resolve(ret);
                return;
            }
        }
        ret.put("launched", false);
        call.resolve(ret);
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
