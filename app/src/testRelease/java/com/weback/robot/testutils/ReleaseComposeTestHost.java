package com.weback.robot.testutils;

import android.app.Application;
import android.content.ComponentName;
import androidx.activity.ComponentActivity;
import org.robolectric.Shadows;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowApplication;

/** Registers the Compose rule's activity only in Robolectric's release-test package manager. */
@Implements(Application.class)
public class ReleaseComposeTestHost extends ShadowApplication {
    @RealObject private Application application;

    @Implementation
    protected void onCreate() {
        Shadow.directlyOn(application, Application.class, "onCreate");
        ComponentName host = new ComponentName(application, ComponentActivity.class);
        Shadows.shadowOf(application.getPackageManager()).addActivityIfNotPresent(host);
    }
}
