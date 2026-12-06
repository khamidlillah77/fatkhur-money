package com.fatkhur.money;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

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

        siapkanMesinAi();
    }

    /** Dashboard disembunyikan sampai mesin AI benar-benar siap. */
    private void siapkanMesinAi() {
        View layar = findViewById(R.id.layar_siap);
        TextView status = findViewById(R.id.tv_siap_status);
        ProgressBar pb = findViewById(R.id.pb_siap);
        View aksi = findViewById(R.id.aksi_siap);

        // Bila sudah siap (mis. rotasi layar), langsung buka
        if (com.fatkhur.money.ai.MesinAi.berjalan()) {
            layar.setVisibility(View.GONE);
            return;
        }

        // Pengguna pernah memilih "Lanjut tanpa AI": jangan kunci dashboard
        // lagi pada peluncuran berikutnya. Penyiapan tetap ditawarkan lewat
        // layar Tanya AI (yang memicu pemasangan sendiri), dan gerbang ini
        // kembali berlaku normal begitu runtime terpasang.
        final SharedPreferences spAi = getSharedPreferences("ai", MODE_PRIVATE);
        if (!com.fatkhur.money.ai.MesinAi.terpasang(this)
                && spAi.getBoolean("gate_dilewati", false)) {
            layar.setVisibility(View.GONE);
            return;
        }

        com.fatkhur.money.ai.MesinAi.mulai(this, new com.fatkhur.money.ai.MesinAi.Status() {
            @Override
            public void onProgres(int persen, String pesan) {
                if (isFinishing() || isDestroyed()) return;
                pb.setProgress(persen);
                status.setText(pesan);
            }

            @Override
            public void onSelesai(boolean sukses, String pesan) {
                if (isFinishing() || isDestroyed()) return;
                if (sukses) {
                    spAi.edit().remove("gate_dilewati").apply();
                    pb.setProgress(100);
                    layar.animate().alpha(0f).setDuration(250).withEndAction(() -> {
                        layar.setVisibility(View.GONE);
                        layar.setAlpha(1f);
                    }).start();
                } else {
                    status.setText(pesan + "\n\nAplikasi tetap bisa dipakai tanpa AI.");
                    aksi.setVisibility(View.VISIBLE);
                }
            }
        });

        findViewById(R.id.btn_cobaLagi).setOnClickListener(v -> {
            aksi.setVisibility(View.GONE);
            pb.setProgress(0);
            status.setText("Mencoba lagi…");
            com.fatkhur.money.ai.MesinAi.mulai(this, new com.fatkhur.money.ai.MesinAi.Status() {
                @Override
                public void onProgres(int persen, String pesan) {
                    if (isFinishing() || isDestroyed()) return;
                    pb.setProgress(persen);
                    status.setText(pesan);
                }

                @Override
                public void onSelesai(boolean sukses, String pesan) {
                    if (isFinishing() || isDestroyed()) return;
                    if (sukses) {
                        pb.setProgress(100);
                        layar.setVisibility(View.GONE);
                    } else {
                        status.setText(pesan);
                        aksi.setVisibility(View.VISIBLE);
                    }
                }
            });
        });

        findViewById(R.id.btn_lanjutTanpaAi).setOnClickListener(v -> {
            // Ingat pilihan ini: peluncuran berikutnya tidak dikunci lagi oleh
            // gerbang penyiapan (lihat pemeriksaan gate_dilewati di atas).
            spAi.edit().putBoolean("gate_dilewati", true).apply();
            layar.setVisibility(View.GONE);
        });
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
