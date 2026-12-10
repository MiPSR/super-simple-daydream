// Copyright 2020, Collabora, Ltd.
// SPDX-License-Identifier: BSL-1.0
/*!
 * @file
 * @brief  Hosts the out-of-process Monado runtime server.
 * @ingroup ipc_android
 */

package org.freedesktop.monado.ipc;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.IBinder;
import android.os.Process;
import android.util.Log;

/**
 * Simplified from Monado's own service: no Hilt, no watchdog, and our own notification. The
 * binder interface is the same IMonado used by Client.java.
 */
public class MonadoService extends Service {
    private static final String TAG = "MonadoService";
    private static final String CHANNEL_ID = "monado_runtime";
    private static final int NOTIFICATION_ID = 8562;

    public static final String SHUTDOWN_ACTION = "org.freedesktop.monado.ipc.SHUTDOWN";

    private MonadoImpl binder;
    private NotificationManager notificationManager;

    @Override
    public void onCreate() {
        super.onCreate();
        binder = new MonadoImpl(this);
        notificationManager = getSystemService(NotificationManager.class);
        notificationManager.createNotificationChannel(
                new NotificationChannel(
                        CHANNEL_ID, "OpenXR runtime", NotificationManager.IMPORTANCE_LOW));

        // The client binds to us first; start ourselves so we can go foreground.
        try {
            startService(new Intent(this, getClass()).setAction(Client.SERVICE_ACTION));
        } catch (IllegalStateException e) {
            Log.w(TAG, "Could not start service explicitly", e);
            startForegroundNotification();
        }

        startInputServiceIfPermitted();
    }

    private void startInputServiceIfPermitted() {
        boolean permitted;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permitted =
                    checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                                    == PackageManager.PERMISSION_GRANTED
                            && checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                                    == PackageManager.PERMISSION_GRANTED;
        } else {
            permitted =
                    checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                            == PackageManager.PERMISSION_GRANTED;
        }
        if (!permitted) {
            Log.i(TAG, "Bluetooth permission missing, controller service not started");
            return;
        }

        try {
            Intent input = new Intent();
            input.setClassName(
                    getPackageName(), "org.supersimpledaydream.app.input.DaydreamInputService");
            startForegroundService(input);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not start Daydream input service", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (Client.SERVICE_ACTION.equals(action)) {
                startForegroundNotification();
            } else if (SHUTDOWN_ACTION.equals(action)) {
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
                // Killing the process is the only way to really stop the
                // runtime while an OpenXR client is still bound to us.
                Process.killProcess(Process.myPid());
            }
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        binder.shutdown();
        super.onDestroy();
    }

    private void startForegroundNotification() {
        PendingIntent shutdownIntent =
                PendingIntent.getForegroundService(
                        this,
                        0,
                        new Intent(SHUTDOWN_ACTION).setPackage(getPackageName()),
                        PendingIntent.FLAG_IMMUTABLE);

        Notification.Action stopAction =
                new Notification.Action.Builder(
                                Icon.createWithResource(
                                        this, android.R.drawable.ic_menu_close_clear_cancel),
                                "Stop runtime",
                                shutdownIntent)
                        .build();

        Notification notification =
                new Notification.Builder(this, CHANNEL_ID)
                        .setContentTitle("Super Simple Daydream")
                        .setContentText("OpenXR runtime running")
                        .setSmallIcon(android.R.drawable.ic_dialog_info)
                        .setOngoing(true)
                        .addAction(stopAction)
                        .build();

        startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                        | ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
    }
}
