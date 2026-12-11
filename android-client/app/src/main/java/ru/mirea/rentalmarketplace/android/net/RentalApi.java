package ru.mirea.rentalmarketplace.android.net;

import java.util.List;
import java.util.Map;
import okhttp3.MultipartBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.*;
import ru.mirea.rentalmarketplace.android.model.RentalDtos.*;

/** The client communicates only with the existing KR3 REST API. */
public interface RentalApi {
  @POST("auth/login")
  Call<AuthResult> login(@Body Map<String, Object> body);

  @POST("auth/2fa/verify")
  Call<AuthResult> verifyCode(@Body Map<String, Object> body);

  @POST("auth/refresh")
  Call<AuthResult> refresh(@Body Map<String, Object> body);

  @POST("auth/logout")
  Call<Void> logout(@Body Map<String, Object> body);

  @GET("auth/me")
  Call<User> me();

  @POST("auth/change-initial-password")
  Call<Void> changeInitialPassword(@Body Map<String, Object> body);

  @POST("auth/change-password")
  Call<Void> changePassword(@Body Map<String, Object> body);

  @GET("analytics/summary")
  Call<Analytics> analytics();

  @GET("requests")
  Call<Page<RentalRequest>> requests(
      @Query("q") String query,
      @Query("page") int page,
      @Query("size") int size,
      @Query("sort") String sort);

  @GET("requests/{id}")
  Call<RentalRequest> request(@Path("id") String id);

  @POST("requests")
  Call<RentalRequest> createRequest(@Body RequestUpsert body);

  @PUT("requests/{id}")
  Call<RentalRequest> updateRequest(@Path("id") String id, @Body RequestUpsert body);

  @DELETE("requests/{id}")
  Call<RentalRequest> archive(@Path("id") String id);

  @POST("requests/{id}/restore")
  Call<RentalRequest> restore(@Path("id") String id);

  @DELETE("requests/{id}/permanent")
  Call<Void> deletePermanently(
      @Path("id") String id, @Header("X-Confirm-Delete") String confirmation);

  @POST("requests/bulk")
  Call<BulkResult> bulk(@Body Map<String, Object> body);

  @Multipart
  @POST("requests/import/preview")
  Call<ImportPreview> preview(@Part MultipartBody.Part file, @Query("mode") String mode);

  @Multipart
  @POST("requests/import/apply")
  Call<ImportResult> applyImport(@Part MultipartBody.Part file, @Query("mode") String mode);

  @Streaming
  @GET("requests/export")
  Call<ResponseBody> export(@Query("q") String query);

  @GET("listings")
  Call<List<Listing>> listings(@Query("activeOnly") boolean activeOnly);

  @POST("listings")
  Call<Listing> createListing(@Body Map<String, Object> body);

  @PUT("listings/{id}")
  Call<Listing> updateListing(@Path("id") String id, @Body Map<String, Object> body);

  @PATCH("listings/{id}/active")
  Call<Listing> setListingActive(
      @Path("id") String id, @Query("active") boolean active, @Query("version") long version);

  @GET("requests/{id}/notes")
  Call<List<Note>> notes(@Path("id") String id);

  @POST("requests/{id}/notes")
  Call<Note> createNote(@Path("id") String id, @Body Map<String, Object> body);

  @PUT("requests/{id}/notes/{note}")
  Call<Note> updateNote(
      @Path("id") String id, @Path("note") String noteId, @Body Map<String, Object> body);

  @DELETE("requests/{id}/notes/{note}")
  Call<Void> deleteNote(@Path("id") String id, @Path("note") String noteId);

  @GET("admin/users")
  Call<Page<User>> users(@Query("page") int page, @Query("size") int size);

  @POST("admin/users")
  Call<User> createUser(@Body Map<String, Object> body);

  @PUT("admin/users/{id}")
  Call<User> updateUser(@Path("id") String id, @Body Map<String, Object> body);

  @POST("admin/users/{id}/reset-password")
  Call<Void> resetPassword(@Path("id") String id, @Body Map<String, Object> body);

  @GET("admin/audit")
  Call<Page<AuditEvent>> audit(
      @Query("q") String query, @Query("page") int page, @Query("size") int size);
}
