package com.fatkhur.money;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.fatkhur.money.widget.WidgetUpdater;
import com.google.android.material.bottomnavigation.BottomNavigationView;

public class MainActivity extends AppCompatActivity {

    private ViewPager2 pager;
    private boolean sudahInit;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashGuard.pasang(this);
        CrashGuard.tawarkanLaporan(this);

        if (savedInstanceState == null) {
            PinHelper.kunciJikaAda(this, this::init);
        } else if (!PinHelper.adaPin(this)) {
            init();
        } else {
            PinHelper.kunciJikaAda(this, this::init);
        }
    }

    /** Dipakai kartu ringkasan usaha di Beranda. */
    public void bukaTabBisnis() {
        if (pager == null) return;
        pager.setCurrentItem(2, false);
        BottomNavigationView nav = findViewById(R.id.bottom_nav);
        if (nav != null) nav.setSelectedItemId(R.id.nav_bisnis);
    }

    private void init() {
        if (sudahInit) return;
        sudahInit = true;
        // Jadwalkan notifikasi briefing pagi (idempoten, tanpa dependensi baru).
        com.fatkhur.money.asisten.BriefingReceiver.jadwalkan(this);
        setContentView(R.layout.activity_main);

        pager = findViewById(R.id.pager);
        pager.setAdapter(new FragmentStateAdapter(this) {
            @NonNull
            @Override
            public Fragment createFragment(int position) {
                switch (position) {
                    case 1: return new LaporanFragment();
                    case 2: return new com.fatkhur.money.bisnis.BisnisFragment();
                    case 3: return new ToolsFragment();
                    case 4: return new LainnyaFragment();
                    default: return new BerandaFragment();
                }
            }

            @Override
            public int getItemCount() {
                return 5;
            }
        });
        pager.setUserInputEnabled(false);
        pager.setOffscreenPageLimit(4);

        BottomNavigationView nav = findViewById(R.id.bottom_nav);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_laporan) pager.setCurrentItem(1, false);
            else if (id == R.id.nav_bisnis) pager.setCurrentItem(2, false);
            else if (id == R.id.nav_tools) pager.setCurrentItem(3, false);
            else if (id == R.id.nav_lainnya) pager.setCurrentItem(4, false);
            else pager.setCurrentItem(0, false);
            return true;
        });

        findViewById(R.id.fab_chat).setOnClickListener(v ->
            startActivity(new Intent(this, TanyaAiActivity.class)));

        com.fatkhur.money.view.FabDraggable.pasang(findViewById(R.id.fab_chat));

        UpdateChecker.cek(this);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == 9001) {
            ExportHelper.tulisCsv(this, uri);
        } else if (requestCode == 9002) {
            ExportHelper.tulisBackup(this, uri);
        } else if (requestCode == 9003) {
            ExportHelper.bacaBackup(this, uri);
        }
    }
}
