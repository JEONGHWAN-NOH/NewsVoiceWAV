package com.newsvoice.tts;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** Compatibility tombstone for work persisted by versions through v7.2. */
public final class NewsVoiceWorker extends Worker {
    public static final String UNIQUE_SYNC="newsvoice_server_sync";
    public NewsVoiceWorker(@NonNull Context context,@NonNull WorkerParameters params){super(context,params);}
    @NonNull @Override public Result doWork(){return Result.success();}
}
