package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.google.android.material.button.MaterialButton;
import ru.mirea.rentalmarketplace.android.R;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.Page;
import ru.mirea.rentalmarketplace.android.ui.adapter.RecordAdapter;

/** A bounded server page is rendered by RecyclerView; refresh never downloads the whole table. */
public abstract class PagedActivity<T> extends BaseActivity {
  protected int page;
  protected final int size = 25;
  protected String query = "";
  protected RecordAdapter<T> adapter;
  protected LinearLayout actions;
  protected EditText search;
  private TextView counter, empty;
  private MaterialButton previous, next;
  private SwipeRefreshLayout refresh;

  protected abstract RecordAdapter<T> createAdapter();

  protected abstract Page<T> fetch() throws Exception;

  protected boolean searchable() {
    return true;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    if (state != null) {
      page = state.getInt("page");
      query = state.getString("query", "");
    }
    getLayoutInflater().inflate(R.layout.screen_paged, content, true);
    search = input(content, R.id.search_input, query);
    content.findViewById(R.id.search_area).setVisibility(searchable() ? View.VISIBLE : View.GONE);
    click(
        content,
        R.id.search_find,
        () -> {
          query = value(search).trim();
          page = 0;
          load();
        });
    actions = content.findViewById(R.id.list_actions);
    empty = content.findViewById(R.id.empty_records);
    refresh = content.findViewById(R.id.list_refresh);
    RecyclerView list = content.findViewById(R.id.list_records);
    list.setLayoutManager(new LinearLayoutManager(this));
    adapter = createAdapter();
    list.setAdapter(adapter);
    refresh.setOnRefreshListener(
        () -> {
          if (busy) refresh.setRefreshing(false);
          else load();
        });
    previous = content.findViewById(R.id.page_previous);
    next = content.findViewById(R.id.page_next);
    counter = content.findViewById(R.id.page_counter);
    click(
        content,
        R.id.page_previous,
        () -> {
          if (page > 0) {
            page--;
            load();
          }
        });
    click(
        content,
        R.id.page_next,
        () -> {
          page++;
          load();
        });
    menu(R.menu.refresh);
    action(R.id.action_refresh, this::load);
  }

  @Override
  protected void onWorkFinished() {
    if (refresh != null) refresh.setRefreshing(false);
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (user() != null && adapter != null) load();
  }

  protected void load() {
    work(
        this::fetch,
        result -> {
          refresh.setRefreshing(false);
          if (result == null) {
            error("Сервер не вернул страницу данных");
            return;
          }
          if (result.page > 0 && result.content.isEmpty() && result.page >= result.totalPages) {
            page = Math.max(0, result.totalPages - 1);
            load();
            return;
          }
          page = result.page;
          adapter.submit(result.content);
          empty.setVisibility(result.content.isEmpty() ? View.VISIBLE : View.GONE);
          counter.setText((page + 1) + " из " + Math.max(1, result.totalPages));
          previous.setEnabled(!result.first);
          next.setEnabled(!result.last);
        });
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    out.putInt("page", page);
    out.putString("query", query);
  }
}
