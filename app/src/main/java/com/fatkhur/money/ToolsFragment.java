package com.fatkhur.money;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fatkhur.money.widget.WidgetUpdater;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class ToolsFragment extends Fragment {

    private DbHelper db;
    private BudgetAdapter budgetAdapter;
    private TagihanAdapter tagihanAdapter;

    @Override
    public View onCreateView(@NonNull LayoutInflater inf, ViewGroup vg, Bundle s) {
        return inf.inflate(R.layout.page_tools, vg, false);
    }

    @Override
    public void onViewCreated(View v, Bundle s) {
        db = DbHelper.get(requireContext());

        budgetAdapter = new BudgetAdapter();
        RecyclerView rvB = v.findViewById(R.id.rv_budget);
        rvB.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvB.setAdapter(budgetAdapter);

        tagihanAdapter = new TagihanAdapter();
        RecyclerView rvT = v.findViewById(R.id.rv_tagihan);
        rvT.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvT.setAdapter(tagihanAdapter);

        v.findViewById(R.id.btn_tambah_budget).setOnClickListener(x -> dialogBudget());
        v.findViewById(R.id.btn_tambah_tagihan).setOnClickListener(x -> dialogTagihan());
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        budgetAdapter.submit(db.semuaBudget(), db.pengeluaranPerKategoriBulanIni());
        tagihanAdapter.submit(db.semuaTagihan());
    }

    private void dialogBudget() {
        if (!isAdded()) return;
        List<Kategori> kat = db.kategoriByJenis(DbHelper.JENIS_KELUAR);
        String[] nama = new String[kat.size()];
        for (int i = 0; i < kat.size(); i++) nama[i] = kat.get(i).ikon + " " + kat.get(i).nama;

        new AlertDialog.Builder(requireContext())
            .setTitle("Atur budget kategori")
            .setItems(nama, (d, w) -> inputNominalBudget(kat.get(w)))
            .show();
    }

    private void inputNominalBudget(Kategori k) {
        if (!isAdded()) return;
        EditText et = new EditText(requireContext());
        et.setHint("Batas per bulan, contoh 1000000");
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);

        for (Budget b : db.semuaBudget()) {
            if (b.kategoriId == k.id) et.setText(String.valueOf(b.batas));
        }

        new AlertDialog.Builder(requireContext())
            .setTitle("Budget: " + k.ikon + " " + k.nama)
            .setView(et)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    db.simpanBudget(k.id, Long.parseLong(et.getText().toString().trim()));
                    refresh();
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                }
            })
            .setNeutralButton("Hapus budget", (d, w) -> {
                db.simpanBudget(k.id, 0);
                refresh();
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogTagihan() {
        if (!isAdded()) return;
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_hutang, null, false);
        EditText nama = v.findViewById(R.id.et_h_nama);
        EditText nominal = v.findViewById(R.id.et_h_nominal);
        EditText ket = v.findViewById(R.id.et_h_ket);
        EditText tempo = v.findViewById(R.id.et_h_tempo);
        ((TextView) v.findViewById(R.id.tv_h_judul)).setText("Tagihan Rutin Baru");
        ket.setHint("Tanggal tagihan tiap bulan (1..28)");
        tempo.setVisibility(View.GONE);

        new AlertDialog.Builder(requireContext())
            .setView(v)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    long n = Long.parseLong(nominal.getText().toString().trim());
                    int hari = 1;
                    try { hari = Integer.parseInt(ket.getText().toString().trim()); } catch (Exception ignored) { }
                    hari = Math.max(1, Math.min(28, hari));
                    db.tambahTagihan(nama.getText().toString().trim(), n, hari);
                    refresh();
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    // ===== Adapter Budget =====

    private class BudgetAdapter extends RecyclerView.Adapter<BudgetHolder> {
        private final List<Budget> data = new ArrayList<>();
        private HashMap<Long, Long> pakai = new HashMap<>();
        private android.content.Context ctx;

        void submit(List<Budget> l, HashMap<Long, Long> p) {
            data.clear();
            data.addAll(l);
            pakai = p;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public BudgetHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            ctx = p.getContext();
            return new BudgetHolder(LayoutInflater.from(ctx).inflate(R.layout.item_budget, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull BudgetHolder h, int pos) {
            Budget b = data.get(pos);
            Kategori k = db.kategoriById(b.kategoriId);
            long terpakai = pakai.getOrDefault(b.kategoriId, 0L);
            int persen = (int) Math.min(100, terpakai * 100 / b.batas);

            h.ikon.setText(k.ikon);
            h.nama.setText(k.nama);
            h.nilai.setText(Util.rupiah(terpakai) + " / " + Util.rupiah(b.batas));
            h.bar.setProgress(persen);

            boolean lewat = terpakai >= b.batas;
            boolean hampir = persen >= 80;
            h.status.setText(lewat ? "⚠ Melebihi budget!"
                : hampir ? "⚠ Hampir habis (" + persen + "%)"
                : "Sisa " + Util.rupiah(Math.max(0, b.batas - terpakai)));
            h.status.setTextColor(ctx.getColor(lewat || hampir ? R.color.expense : R.color.muted));
            h.bar.setProgressTintList(android.content.res.ColorStateList.valueOf(
                ctx.getColor(lewat ? R.color.expense : hampir ? Color.rgb(253, 203, 110) : R.color.income)));

            h.itemView.setOnClickListener(x -> {
                if (!isAdded()) return;
                inputNominalBudget(k);
            });
            h.itemView.setOnLongClickListener(x -> {
                if (!isAdded()) return true;
                db.simpanBudget(k.id, 0);
                refresh();
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }

    static class BudgetHolder extends RecyclerView.ViewHolder {
        TextView ikon, nama, nilai, status;
        ProgressBar bar;

        BudgetHolder(View v) {
            super(v);
            ikon = v.findViewById(R.id.tv_b_ikon);
            nama = v.findViewById(R.id.tv_b_nama);
            nilai = v.findViewById(R.id.tv_b_nilai);
            status = v.findViewById(R.id.tv_b_status);
            bar = v.findViewById(R.id.pb_budget);
        }
    }

    // ===== Adapter Tagihan =====

    private class TagihanAdapter extends RecyclerView.Adapter<TagihanHolder> {
        private final List<Tagihan> data = new ArrayList<>();
        private android.content.Context ctx;

        void submit(List<Tagihan> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public TagihanHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            ctx = p.getContext();
            return new TagihanHolder(LayoutInflater.from(ctx).inflate(R.layout.item_tagihan, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull TagihanHolder h, int pos) {
            Tagihan t = data.get(pos);
            h.nama.setText("🧾 " + t.nama);
            String kapan = t.terakhirDicatat == 0 ? "belum pernah dicatat"
                : "terakhir: " + Util.tanggal(t.terakhirDicatat);
            h.sub.setText("Tgl " + t.hariKe + " tiap bulan · " + kapan);
            h.nominal.setText(Util.rupiah(t.nominal));
            h.catat.setOnClickListener(x -> {
                if (!isAdded()) return;
                long kategoriId = 0;
                for (Kategori k : db.kategoriByJenis(DbHelper.JENIS_KELUAR)) {
                    if (k.nama.toLowerCase().contains("tagihan")) { kategoriId = k.id; break; }
                }
                db.tambahTransaksi(DbHelper.JENIS_KELUAR, t.nominal, kategoriId, dompetPertama(), t.nama);
                db.tandaiTagihanTercatat(t.id);
                WidgetUpdater.updateAll(requireContext());
                Toast.makeText(requireContext(), "Tercatat: " + Util.rupiah(t.nominal), Toast.LENGTH_SHORT).show();
                refresh();
            });
            h.itemView.setOnLongClickListener(x -> {
                if (!isAdded()) return true;
                new AlertDialog.Builder(requireContext())
                    .setTitle("Hapus tagihan")
                    .setMessage(t.nama)
                    .setPositiveButton("Hapus", (d, w) -> { db.hapusTagihan(t.id); refresh(); })
                    .setNegativeButton("Batal", null)
                    .show();
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }

    static class TagihanHolder extends RecyclerView.ViewHolder {
        TextView nama, sub, nominal;
        View catat;

        TagihanHolder(View v) {
            super(v);
            nama = v.findViewById(R.id.tv_t_nama);
            sub = v.findViewById(R.id.tv_t_sub);
            nominal = v.findViewById(R.id.tv_t_nominal);
            catat = v.findViewById(R.id.btn_catat);
        }
    }

    private long dompetPertama() {
        List<Dompet> d = db.semuaDompet();
        return d.isEmpty() ? 0 : d.get(0).id;
    }
}
