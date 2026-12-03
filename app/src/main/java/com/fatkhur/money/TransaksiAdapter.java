package com.fatkhur.money;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class TransaksiAdapter extends RecyclerView.Adapter<TransaksiAdapter.Holder> {

    public interface OnLongClick {
        void onHapus(Transaksi t);
    }

    public interface OnClick {
        void onPilih(Transaksi t);
    }

    private final List<Transaksi> data = new ArrayList<>();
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
        data.clear();
        data.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_transaksi, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int pos) {
        Transaksi t = data.get(pos);
        Kategori k = db.kategoriById(t.kategoriId);
        Dompet d = db.dompetById(t.dompetId);

        h.ikon.setText(k.ikon);
        h.judul.setText(k.nama);
        h.sub.setText(t.keterangan.isEmpty() ? d.nama : t.keterangan + " · " + d.nama);
        h.sub.append(" · " + Util.tanggal(t.waktu));
        boolean masuk = t.jenis == DbHelper.JENIS_MASUK;
        h.nominal.setText((masuk ? "+" : "−") + Util.rupiah(t.nominal));
        h.nominal.setTextColor(h.itemView.getContext().getColor(masuk ? R.color.income : R.color.expense));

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
        return data.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        TextView ikon, judul, sub, nominal;

        Holder(View v) {
            super(v);
            ikon = v.findViewById(R.id.tv_ikon);
            judul = v.findViewById(R.id.tv_judul);
            sub = v.findViewById(R.id.tv_sub);
            nominal = v.findViewById(R.id.tv_nominal);
        }
    }
}
