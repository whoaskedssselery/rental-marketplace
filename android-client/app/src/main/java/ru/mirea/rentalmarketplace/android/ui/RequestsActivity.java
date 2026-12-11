package ru.mirea.rentalmarketplace.android.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.MenuItem;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.*;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;
import ru.mirea.rentalmarketplace.android.ui.adapter.RecordAdapter;
import ru.mirea.rentalmarketplace.android.util.*;

public final class RequestsActivity extends PagedActivity<RentalRequest> {
  private final Set<String> selected = new LinkedHashSet<>();
  private MenuItem bulk;
  private String importMode = "CREATE_ONLY";
  private final ActivityResultLauncher<String[]> picker =
      registerForActivityResult(
          new ActivityResultContracts.OpenDocument(),
          uri -> {
            if (uri == null) return;
            String mode = importMode;
            work(
                () -> {
                  byte[] bytes = DocumentFiles.readCsv(getContentResolver(), uri);
                  ImportPreview preview =
                      app.client.execute(app.client.api.preview(part(bytes), mode));
                  return new Preview(bytes, mode, preview);
                },
                this::preview);
          });
  private final ActivityResultLauncher<String> saver =
      registerForActivityResult(
          new ActivityResultContracts.CreateDocument("text/csv"),
          uri -> {
            if (uri == null) return;
            String filter = query;
            work(
                () -> {
                  try (ResponseBody body = app.client.execute(app.client.api.export(filter))) {
                    if (body == null) throw new java.io.IOException("Сервер не вернул CSV");
                    DocumentFiles.write(getContentResolver(), uri, body.byteStream());
                  }
                  return true;
                },
                done -> notice("CSV сохранён в выбранный файл"));
          });

  private static final class Preview {
    final byte[] bytes;
    final String mode;
    final ImportPreview result;

    Preview(byte[] bytes, String mode, ImportPreview result) {
      this.bytes = bytes;
      this.mode = mode;
      this.result = result;
    }
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    title("Заявки на аренду");
    ((com.google.android.material.textfield.TextInputLayout) search.getTag())
        .setHelperText("Фильтры: статус:new залог:да цена>=1000 архив:да");
    if (user().canEdit()) {
      action("Создать заявку", () -> open(RequestFormActivity.class));
      bulk =
          ((com.google.android.material.appbar.MaterialToolbar)
                  findViewById(ru.mirea.rentalmarketplace.android.R.id.toolbar))
              .getMenu()
              .add("Массовая операция (0)");
      bulk.setOnMenuItemClickListener(
          item -> {
            if (!busy) bulkDialog();
            return true;
          });
      bulk.setEnabled(false);
      action(
          "Импорт CSV",
          () ->
              new MaterialAlertDialogBuilder(this)
                  .setTitle("Режим импорта")
                  .setItems(
                      new String[] {"Только создание", "Обновление по внешнему номеру"},
                      (dialog, which) -> {
                        importMode = which == 0 ? "CREATE_ONLY" : "UPSERT_BY_EXTERNAL_ID";
                        picker.launch(new String[] {"*/*"});
                      })
                  .show());
      action("Экспорт CSV", () -> saver.launch("rental-requests.csv"));
    }
  }

  @Override
  protected RecordAdapter<RentalRequest> createAdapter() {
    RecordAdapter<RentalRequest> result =
        new RecordAdapter<>(
            r -> r.id,
            r -> r.requestNumber + " · " + r.listingTitle,
            r ->
                RentalFormat.label(r.status)
                    + " · "
                    + RentalFormat.money(r.totalPrice)
                    + (r.archived ? " · В архиве" : "")
                    + "\n"
                    + RentalFormat.date(r.startDate)
                    + " — "
                    + RentalFormat.date(r.endDate),
            r -> startActivity(new Intent(this, RequestDetailActivity.class).putExtra("id", r.id)));
    if (user().canEdit())
      result.selectable(
          selected,
          id -> {
            if (!selected.remove(id)) {
              if (selected.size() < 500) selected.add(id);
              else notice("Можно выбрать не более 500 заявок");
            }
            bulk.setTitle("Массовая операция (" + selected.size() + ")");
            bulk.setEnabled(!selected.isEmpty());
          });
    return result;
  }

  @Override
  protected Page<RentalRequest> fetch() throws Exception {
    return app.client.execute(app.client.api.requests(query, page, size, "created,desc"));
  }

  private void bulkDialog() {
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(dp(16), 0, dp(16), 0);
    String[] codes = {"ARCHIVE", "RESTORE", "SET_STATUS", "ADD_TAG", "REMOVE_TAG"};
    Spinner action =
        choice(
            form,
            "Действие",
            new String[] {
              "Архивировать", "Восстановить", "Изменить статус", "Добавить тег", "Удалить тег"
            },
            0);
    Spinner status =
        choice(
            form,
            "Статус",
            Arrays.stream(RentalFormat.STATUSES).map(RentalFormat::label).toArray(String[]::new),
            0);
    EditText tag = field(form, "Тег", "", InputType.TYPE_CLASS_TEXT);
    AlertDialog dialog =
        new MaterialAlertDialogBuilder(this)
            .setTitle("Выбрано: " + selected.size())
            .setView(form)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Выполнить", null)
            .create();
    dialog.setOnShowListener(
        d ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    v -> {
                      String code = codes[action.getSelectedItemPosition()],
                          text = value(tag).trim();
                      if ((code.equals("ADD_TAG") || code.equals("REMOVE_TAG"))
                          && (text.isEmpty() || text.length() > 50)) {
                        tag.setError("Тег от 1 до 50 символов");
                        return;
                      }
                      Map<String, Object> body = new HashMap<>();
                      body.put("ids", new ArrayList<>(selected));
                      body.put("action", code);
                      if (code.equals("SET_STATUS"))
                        body.put("status", RentalFormat.STATUSES[status.getSelectedItemPosition()]);
                      if (code.endsWith("TAG")) body.put("tag", text);
                      work(
                          () -> app.client.execute(app.client.api.bulk(body)),
                          result -> {
                            dialog.dismiss();
                            selected.clear();
                            bulk.setEnabled(false);
                            bulk.setTitle("Массовая операция (0)");
                            StringBuilder message =
                                new StringBuilder(
                                    "Успешно: " + result.succeeded + " из " + result.requested);
                            if (result.failures != null)
                              for (BulkFailure failure : result.failures)
                                message
                                    .append("\n")
                                    .append(failure.id)
                                    .append(": ")
                                    .append(failure.message);
                            notice(message.toString());
                            load();
                          });
                    }));
    showForm(dialog);
  }

  private static MultipartBody.Part part(byte[] bytes) {
    return MultipartBody.Part.createFormData(
        "file", "rental-import.csv", RequestBody.create(MediaType.parse("text/csv"), bytes));
  }

  private void preview(Preview file) {
    ImportPreview data = file.result;
    StringBuilder message =
        new StringBuilder(
            "Строк: "
                + data.totalRows
                + "\nКорректных: "
                + data.validRows
                + "\nС ошибками: "
                + data.invalidRows);
    if (data.issues != null)
      data.issues.stream()
          .limit(20)
          .forEach(
              issue ->
                  message.append("\nСтрока ").append(issue.row).append(": ").append(issue.message));
    MaterialAlertDialogBuilder dialog =
        new MaterialAlertDialogBuilder(this)
            .setTitle("Проверка CSV")
            .setMessage(message)
            .setNegativeButton("Закрыть", null);
    if (data.invalidRows == 0 && data.validRows > 0)
      dialog.setPositiveButton(
          "Импортировать",
          (d, w) ->
              work(
                  () -> app.client.execute(app.client.api.applyImport(part(file.bytes), file.mode)),
                  result -> {
                    notice(
                        "Создано: "
                            + result.created
                            + "\nОбновлено: "
                            + result.updated
                            + "\nПропущено: "
                            + result.skipped
                            + "\nОшибок: "
                            + (result.issues == null ? 0 : result.issues.size()));
                    load();
                  }));
    dialog.show();
  }
}
