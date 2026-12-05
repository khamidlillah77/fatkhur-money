package com.fatkhur.money;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class TransaksiAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnLongClick {
        void onHapus(Transaksi t);
    }

    public interface OnClick {
        void onPilih(Transaksi t);
    }

    private static final int TIPE_GRUP = 0;
    private static final int TIPE_TX = 1;

    private static final SimpleDateFormat JAM =
        new SimpleDateFormat("HH:mm", new Locale("id", "ID"));

    private final List<Object> tampil = new ArrayList<>(); // campuran String grup & Transaksi
    private final DbHelper db;
    private final OnLongClick listener;
    private final OnClick onClick;

    public TransaksiAdapter(DbHelper db, OnLongClick listener) {
        this(db, listener, null);
    }

    public TransaksiAdapter(DbHelper db, OnLongClick listener, OnClick onClick) {
        this.db = db;
        this.listener = listener;
        this.onClick = onClick;
    }

    public void submit(List<Transaksi> list) {
        tampil.clear();
        String grupTerakhir = null;
        for (Transaksi t : list) {
            String grup = Util.namaGrupHari(t.waktu);
            if (!grup.equals(grupTerakhir)) {
                tampil.add(grup);
                grupTerakhir = grup;
            }
            tampil.add(t);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return tampil.get(position) instanceof String ? TIPE_GRUP : TIPE_TX;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == TIPE_GRUP) {
            return new GrupHolder(inf.inflate(R.layout.item_grup_tanggal, parent, false));
        }
        return new Holder(inf.inflate(R.layout.item_transaksi, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder vh, int pos) {
        Object item = tampil.get(pos);
        if (item instanceof String) {
            ((GrupHolder) vh).grup.setText((String) item);
            return;
        }
        Transaksi t = (Transaksi) item;
        Holder h = (Holder) vh;
        Kategori k = db.kategoriById(t.kategoriId);
        Dompet d = db.dompetById(t.dompetId);

        // Redesign 2027: emoji kategori di DB dipetakan ke ikon vektor saat render
        IkonKategori.tampilkan(h.ikonVektor, h.ikon, k.ikon);
        h.judul.setText(t.keterangan.isEmpty() ? k.nama : t.keterangan);
        h.sub.setText(k.nama + " · " + d.nama);
        boolean masuk = t.jenis == DbHelper.JENIS_MASUK;
        h.nominal.setText((masuk ? "+" : "−") + Util.rupiah(t.nominal));
        h.nominal.setTextColor(h.itemView.getContext().getColor(masuk ? R.color.income : R.color.expense));
        h.jam.setText(JAM.format(new Date(t.waktu)));

        h.itemView.setOnLongClickListener(v -> {
            listener.onHapus(t);
            return true;
        });
        if (onClick != null) {
            h.itemView.setOnClickListener(v -> onClick.onPilih(t));
        }
    }

    @Override
    public int getItemCount() {
        return tampil.size();
    }

    static class GrupHolder extends RecyclerView.ViewHolder {
        TextView grup;

        GrupHolder(View v) {
            super(v);
            grup = v.findViewById(R.id.tv_grup);
        }
    }

    static class Holder extends RecyclerView.ViewHolder {
        TextView ikon, judul, sub, nominal, jam;
        ImageView ikonVektor;

        Holder(View v) {
            super(v);
            ikon = v.findViewById(R.id.tv_ikon);
            ikonVektor = v.findViewById(R.id.iv_ikon);
            judul = v.findViewById(R.id.tv_judul);
            sub = v.findViewById(R.id.tv_sub);
            nominal = v.findViewById(R.id.tv_nominal);
            jam = v.findViewById(R.id.tv_jam);
        }
    }
}
