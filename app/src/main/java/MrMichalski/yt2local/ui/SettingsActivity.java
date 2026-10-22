package MrMichalski.yt2local.ui;

import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ActivitySettingsBinding;
import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.engine.Settings;
import MrMichalski.yt2local.engine.Ytdlp;
import MrMichalski.yt2local.util.Async;

public class SettingsActivity extends AppCompatActivity {

    private ActivitySettingsBinding binding;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationOnClickListener(v -> finish());

        int parallelism = Settings.parallelism(this);
        binding.parallelism.setValue(parallelism);
        binding.parallelismValue.setText(String.valueOf(parallelism));
        binding.parallelism.addOnChangeListener((slider, value, fromUser) -> {
            int n = Math.round(value);
            binding.parallelismValue.setText(String.valueOf(n));
            DownloadManager.get(this).setParallelism(n);
        });

        int sleep = Settings.sleepRequests(this);
        binding.sleep.setValue(sleep);
        binding.sleepValue.setText(sleepLabel(sleep));
        binding.sleep.addOnChangeListener((slider, value, fromUser) -> {
            int n = Math.round(value);
            binding.sleepValue.setText(sleepLabel(n));
            Settings.setSleepRequests(this, n);
        });

        showVersion();
        binding.update.setOnClickListener(v -> update());
    }

    private String sleepLabel(int seconds) {
        return seconds == 0 ? getString(R.string.sleep_value_none)
                : getString(R.string.sleep_value, seconds);
    }

    private void showVersion() {
        Async.io(() -> {
            Ytdlp.ensureInit(this);
            return Ytdlp.version(this);
        }, result -> {
            String v = result.ok() ? result.value : null;
            binding.version.setText(v == null
                    ? getString(R.string.ytdlp_version_unknown)
                    : getString(R.string.ytdlp_version, v));
        });
    }

    private void update() {
        binding.update.setEnabled(false);
        binding.update.setText(R.string.updating_ytdlp);
        Async.io(() -> {
            Ytdlp.ensureInit(this);
            return Ytdlp.update(this);
        }, result -> {
            binding.update.setEnabled(true);
            binding.update.setText(R.string.update_ytdlp);
            Snackbars.show(binding.getRoot(), getString(R.string.update_result,
                    result.ok() ? String.valueOf(result.value) : result.message()));
            showVersion();
        });
    }
}
