package ru.mirea.rentalmarketplace.android.ui;

import android.os.Bundle;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;
import ru.mirea.rentalmarketplace.android.ui.adapter.RecordAdapter;
import ru.mirea.rentalmarketplace.android.util.RentalFormat;

public final class AuditActivity extends PagedActivity<AuditEvent> {
  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    if (user() == null) return;
    if (!user().hasRole("ADMIN")) {
      finish();
      return;
    }
    title("Журнал аудита");
  }

  @Override
  protected RecordAdapter<AuditEvent> createAdapter() {
    return new RecordAdapter<>(
        e -> e.id,
        e -> e.eventType + " · " + RentalFormat.time(e.occurredAt),
        e -> e.actorEmail + "\n" + e.summary,
        e ->
            notice(
                e.summary
                    + "\nПользователь: "
                    + e.actorEmail
                    + "\nВремя: "
                    + RentalFormat.time(e.occurredAt)
                    + "\nКод запроса: "
                    + e.correlationId));
  }

  @Override
  protected Page<AuditEvent> fetch() throws Exception {
    return app.client.execute(app.client.api.audit(query, page, size));
  }
}
