package com.weback.robot.app.local.diagnostics

import org.junit.Test

class DiagnosticNoPersistenceScanTest {
    @Test fun inspectorCannotPersistOrScheduleWork() {
        InspectorSources.exclude("openFileOutput", "FileOutputStream", "Files.", "java.io.File",
            "getSharedPreferences", "SharedPreferences", "Room", "SQLite", "DataStore", "WorkManager",
            "JobScheduler", "AlarmManager", "FileProvider", "ContentProvider", "MediaStore",
            "getExternalFilesDir", "android.util.Log")
    }
}
