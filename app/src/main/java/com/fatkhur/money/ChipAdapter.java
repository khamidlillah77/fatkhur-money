package com.fatkhur.money;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class ChipAdapter<T> extends RecyclerView.Adapter<ChipAdapter.Holder> {

    public interface Label<T> {
        String text(T item);
    }

    public interface OnPick<T> {
        void pick(T item);
    }

    private final List<T> data = new ArrayList<>();
    private final Label<T> label;
    private final OnPick<T> onPick;
    private int selected = 0;

    public ChipAdapter(Label<T> label, OnPick<T> onPick) {
        this.label = label;
        this.onPick = onPick;
    }

    public void submit(List<T> list) {
        data.clear();
        data.addAll(list);
        selected = 0;
        notifyDataSetChanged();
    }

    public void submitAt(List<T> list, int idx) {
        data.clear();
        data.addAll(list);
        selected = Math.max(0, Math.min(idx, data.size() - 1));
        notifyDataSetChanged();
    }

    public T selected() {
        if (selected < data.size()) return data.get(selected);
        return null;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chip, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int pos) {
        T item = data.get(pos);
        h.chip.setText(label.text(item));
        boolean on = pos == selected;
        h.chip.setBackgroundResource(on ? R.color.primary : R.color.surface);
        h.chip.setTextColor(ContextCompat.getColor(h.chip.getContext(), on ? R.color.on_surface : R.color.muted));
        h.chip.setOnClickListener(v -> {
            selected = h.getBindingAdapterPosition();
            notifyDataSetChanged();
            onPick.pick(item);
        });
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        TextView chip;

        Holder(View v) {
            super(v);
            chip = v.findViewById(R.id.tv_chip);
        }
    }
}
