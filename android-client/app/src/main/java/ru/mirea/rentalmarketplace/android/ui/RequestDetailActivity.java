package ru.mirea.rentalmarketplace.android.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.*;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;
import ru.mirea.rentalmarketplace.android.util.RentalFormat;

public final class RequestDetailActivity extends BaseActivity {
  private String id;

  private static final class Detail {
    final RentalRequest request;
    final List<Note> notes;

    Detail(RentalRequest request, List<Note> notes) {
      this.request = request;
      this.notes = notes;
    }
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    id = getIntent().getStringExtra("id");
    title("Карточка заявки");
    screen();
    button(column, "Обновить", this::load);
    if (id == null) {
      error("Заявка не выбрана");
      finish();
    }
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (user() != null && id != null) load();
  }

  private void load() {
    boolean notes = user().canEdit();
    work(
        () ->
            new Detail(
                app.client.execute(app.client.api.request(id)),
                notes ? app.client.execute(app.client.api.notes(id)) : List.of()),
        this::show);
  }

  private void show(Detail data) {
    RentalRequest request = data.request;
    LinearLayout list = screen();
    heading(list, request.requestNumber);
    text(list, request.listingTitle + " · " + request.listingCode);
    text(
        list,
        "Арендатор: "
            + request.renterName
            + "\nСтатус: "
            + RentalFormat.label(request.status)
            + "\nПериод: "
            + RentalFormat.date(request.startDate)
            + " — "
            + RentalFormat.date(request.endDate)
            + "\nДней аренды: "
            + request.rentalDays
            + "\nСумма: "
            + RentalFormat.money(request.totalPrice)
            + "\nЗалог: "
            + (request.depositPaid ? "Оплачен" : "Не оплачен")
            + "\nПриоритет: "
            + RentalFormat.label(request.priorityLevel)
            + "\nМесто выдачи: "
            + Objects.toString(request.pickupLocation, "—")
            + "\nКомментарий: "
            + Objects.toString(request.renterComment, "—")
            + "\nТеги: "
            + (request.tags == null || request.tags.isEmpty()
                ? "—"
                : String.join(", ", request.tags))
            + (request.archived ? "\nВ архиве" : "")
            + "\nОбновлена: "
            + RentalFormat.time(request.updatedAt));
    button(list, "Обновить", this::load);
    if (user().canEdit()) {
      button(
          list,
          "Редактировать",
          () -> startActivity(new Intent(this, RequestFormActivity.class).putExtra("id", id)));
      button(
          list,
          request.archived ? "Восстановить" : "Архивировать",
          () ->
              confirm(
                  request.archived ? "Восстановить заявку?" : "Переместить заявку в архив?",
                  () ->
                      work(
                          () ->
                              app.client.execute(
                                  request.archived
                                      ? app.client.api.restore(id)
                                      : app.client.api.archive(id)),
                          done -> load())));
      if (request.archived && user().hasRole("ADMIN"))
        button(
            list,
            "Удалить окончательно",
            () ->
                confirm(
                    "Заявка будет удалена без возможности восстановления. Сервер должен разрешать"
                        + " окончательное удаление.",
                    () ->
                        work(
                            () ->
                                app.client.execute(
                                    app.client.api.deletePermanently(id, "PERMANENTLY_DELETE")),
                            done -> finish())));
      heading(list, "Заметки");
      button(list, "Добавить заметку", () -> editNote(null));
      if (data.notes.isEmpty()) text(list, "Заметок пока нет");
      for (Note note : data.notes) {
        text(
            list,
            (note.pinned ? "Закреплена · " : "")
                + note.authorName
                + "\n"
                + RentalFormat.time(note.createdAt)
                + "\n"
                + note.body);
        if (user().hasRole("ADMIN") || user().id.equals(note.authorId)) {
          button(list, "Изменить заметку", () -> editNote(note));
          button(
              list,
              "Удалить заметку",
              () ->
                  confirm(
                      "Удалить заметку?",
                      () ->
                          work(
                              () -> app.client.execute(app.client.api.deleteNote(id, note.id)),
                              done -> load())));
        }
      }
    }
  }

  private void editNote(Note note) {
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(dp(16), 0, dp(16), 0);
    EditText body =
        field(
            form,
            "Текст заметки",
            note == null ? "" : note.body,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    CheckBox pinned = check(form, "Закрепить", note != null && note.pinned);
    AlertDialog dialog =
        new MaterialAlertDialogBuilder(this)
            .setTitle(note == null ? "Новая заметка" : "Изменить заметку")
            .setView(form)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null)
            .create();
    dialog.setOnShowListener(
        d ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    v -> {
                      String text = value(body).trim();
                      if (text.isEmpty() || text.length() > 4000) {
                        body.setError("Введите от 1 до 4000 символов");
                        return;
                      }
                      Map<String, Object> values = new HashMap<>();
                      values.put("body", text);
                      values.put("pinned", pinned.isChecked());
                      if (note != null) values.put("version", note.version);
                      work(
                          () ->
                              app.client.execute(
                                  note == null
                                      ? app.client.api.createNote(id, values)
                                      : app.client.api.updateNote(id, note.id, values)),
                          done -> {
                            dialog.dismiss();
                            load();
                          });
                    }));
    showForm(dialog);
  }
}
