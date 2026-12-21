# WorkManager creates workers reflectively from the class name stored in its database.
-keep class io.github.juiceweird.oncfwidget.widget.RefreshWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Readable crash line numbers without leaking source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
