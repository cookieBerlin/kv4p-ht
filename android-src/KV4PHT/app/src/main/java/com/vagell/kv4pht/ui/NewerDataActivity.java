package com.vagell.kv4pht.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.vagell.kv4pht.R;
import com.vagell.kv4pht.data.AppDatabase;

/** Says that the data is from a newer version of the app, in place of the screen that would read it. */
public class NewerDataActivity extends AppCompatActivity {
    /**
     * For {@code onCreate} of each screen that reads the data: true if this screen has given way,
     * and must not go on.
     */
    static boolean blocks(Activity activity) {
        if (!AppDatabase.isFromNewerVersion(activity)) {
            return false;
        }
        activity.startActivity(new Intent(activity, NewerDataActivity.class));
        activity.finish();
        return true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_newer_data);
    }
}
