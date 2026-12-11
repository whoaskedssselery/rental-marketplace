package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import com.google.android.material.button.MaterialButton;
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
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(12), dp(8), dp(12), dp(8));
    content.addView(root);
    if (searchable()) {
      LinearLayout searchArea = new LinearLayout(this);
      boolean wide = getResources().getConfiguration().screenWidthDp >= 600;
      searchArea.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
      searchArea.setGravity(Gravity.CENTER_VERTICAL);
      root.addView(searchArea, new LinearLayout.LayoutParams(-1, -2));
      search = field(searchArea, "Поиск", query, InputType.TYPE_CLASS_TEXT);
      MaterialButton find =
          button(
              searchArea,
              "Найти",
              () -> {
                query = value(search).trim();
                page = 0;
                load();
              });
      if (wide) {
        ((View) search.getTag()).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams findParams = new LinearLayout.LayoutParams(-2, -2);
        findParams.leftMargin = dp(8);
        find.setLayoutParams(findParams);
      }
    }
    actions = new LinearLayout(this);
    actions.setOrientation(LinearLayout.VERTICAL);
    root.addView(actions);
    empty = text(root, "Записей пока нет");
    empty.setVisibility(View.GONE);
    refresh = new SwipeRefreshLayout(this);
    RecyclerView list = new RecyclerView(this);
    list.setLayoutManager(new LinearLayoutManager(this));
    adapter = createAdapter();
    list.setAdapter(adapter);
    refresh.addView(list);
    root.addView(refresh, new LinearLayout.LayoutParams(-1, 0, 1));
    refresh.setOnRefreshListener(
        () -> {
          if (busy) refresh.setRefreshing(false);
          else load();
        });
    LinearLayout pager = new LinearLayout(this);
    pager.setGravity(Gravity.CENTER_VERTICAL);
    root.addView(pager);
    previous = new MaterialButton(this);
    previous.setText("Назад");
    previous.setMinHeight(dp(48));
    previous.setOnClickListener(
        v -> {
          if (!busy && page > 0) {
            page--;
            load();
          }
        });
    pager.addView(previous);
    counter = new TextView(this);
    counter.setGravity(Gravity.CENTER);
    pager.addView(counter, new LinearLayout.LayoutParams(0, -2, 1));
    next = new MaterialButton(this);
    next.setText("Вперёд");
    next.setMinHeight(dp(48));
    next.setOnClickListener(
        v -> {
          if (!busy) {
            page++;
            load();
          }
        });
    pager.addView(next);
    previous.setEnabled(false);
    next.setEnabled(false);
    action("Обновить", this::load);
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
