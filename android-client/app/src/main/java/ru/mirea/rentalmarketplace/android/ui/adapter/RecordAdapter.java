package ru.mirea.rentalmarketplace.android.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import ru.mirea.rentalmarketplace.android.R;

public final class RecordAdapter<T> extends RecyclerView.Adapter<RecordAdapter.Holder> {
  private List<T> records = new ArrayList<>();
  private final Function<T, String> id, title, subtitle;
  private final Consumer<T> open;
  private Set<String> selected;
  private Consumer<String> toggle;

  public RecordAdapter(
      Function<T, String> id,
      Function<T, String> title,
      Function<T, String> subtitle,
      Consumer<T> open) {
    this.id = id;
    this.title = title;
    this.subtitle = subtitle;
    this.open = open;
  }

  public void selectable(Set<String> selected, Consumer<String> toggle) {
    this.selected = selected;
    this.toggle = toggle;
  }

  public void submit(List<T> records) {
    this.records = records == null ? new ArrayList<>() : new ArrayList<>(records);
    notifyDataSetChanged();
  }

  @Override
  public int getItemCount() {
    return records.size();
  }

  @NonNull
  @Override
  public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
    return new Holder(
        LayoutInflater.from(parent.getContext()).inflate(R.layout.row_record, parent, false));
  }

  @Override
  public void onBindViewHolder(@NonNull Holder holder, int position) {
    T item = records.get(position);
    String key = id.apply(item);
    holder.title.setText(title.apply(item));
    holder.subtitle.setText(subtitle.apply(item));
    holder.itemView.setOnClickListener(v -> open.accept(item));
    holder.check.setOnCheckedChangeListener(null);
    holder.check.setVisibility(selected == null ? View.GONE : View.VISIBLE);
    holder.check.setChecked(selected != null && selected.contains(key));
    holder.check.setContentDescription("Выбрать: " + title.apply(item));
    holder.check.setOnCheckedChangeListener(
        (view, checked) -> {
          if (toggle != null) toggle.accept(key);
        });
  }

  static final class Holder extends RecyclerView.ViewHolder {
    final TextView title, subtitle;
    final CheckBox check;

    Holder(View view) {
      super(view);
      title = view.findViewById(R.id.title);
      subtitle = view.findViewById(R.id.subtitle);
      check = view.findViewById(R.id.selected);
    }
  }
}
