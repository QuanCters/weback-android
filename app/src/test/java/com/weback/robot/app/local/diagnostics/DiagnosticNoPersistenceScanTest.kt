package com.weback.robot.app.local.diagnostics

import org.junit.Test

class DiagnosticNoPersistenceScanTest {
    @Test fun inspectorCannotPersistOrScheduleWork() {
        // The plain-text inspector has no serialization sites that can feed a store.
        InspectorSources.exclude("openFileOutput", "FileOutputStream", "Files.", "java.io.File",
            "getSharedPreferences", "SharedPreferences", "encodeToString", "Room", "SQLite", "DataStore", "WorkManager",
            "JobScheduler", "AlarmManager", "FileProvider", "ContentProvider", "MediaStore",
            "getExternalFilesDir", "android.util.Log")
    }
}
