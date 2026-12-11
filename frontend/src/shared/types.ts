export type Role = 'RENTER' | 'OWNER' | 'ADMIN';
export type Status =
  | 'NEW'
  | 'CONFIRMED'
  | 'ACTIVE'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'REJECTED';
export type Priority = 'URGENT' | 'HIGH' | 'NORMAL' | 'LOW' | 'NOT_APPLICABLE';
export interface CurrentUser {
  id: string;
  email: string;
  displayName: string;
  roles: Role[];
  passwordChangeRequired: boolean;
}
export interface User extends CurrentUser {
  enabled: boolean;
  createdAt: string;
  version: number;
}
export interface Session {
  accessToken: string;
  user: CurrentUser;
}
export interface Challenge {
  codeRequired: true;
  challengeId: string;
}
export interface Page<T> {
  content: T[];
  page: number;
  totalPages: number;
  totalElements: number;
  first: boolean;
  last: boolean;
}
export interface Listing {
  id: string;
  code: string;
  title: string;
  description: string;
  category: string;
  pricePerDay: number;
  ownerId: string;
  ownerName: string;
  active: boolean;
  createdAt: string;
  version: number;
}
export interface RentalRequest {
  id: string;
  requestNumber: string;
  listingId: string;
  listingCode: string;
  listingTitle: string;
  renterId: string;
  renterName: string;
  startDate: string;
  endDate: string;
  rentalDays: number;
  status: Status;
  totalPrice: number;
  depositPaid: boolean;
  priorityLevel: Priority;
  pickupLocation: string;
  renterComment: string;
  archived: boolean;
  tags: string[];
  createdAt: string;
  updatedAt: string;
  version: number;
}
export interface Note {
  id: string;
  authorName: string;
  body: string;
  pinned: boolean;
  createdAt: string;
  version: number;
}
export interface AuditEvent {
  id: string;
  occurredAt: string;
  actorEmail: string;
  eventType: string;
  entityType: string;
  entityId: string;
  summary: string;
  correlationId: string;
}
export interface NamedCount {
  name: string;
  count: number;
}
export interface Analytics {
  total: number;
  active: number;
  archived: number;
  withDeposit: number;
  averageTotalPrice: number;
  byListing: NamedCount[];
  byStatus: NamedCount[];
  byPriority: NamedCount[];
}
export interface BulkResult {
  requested: number;
  succeeded: number;
  failures: { id: string; message: string }[];
}
export interface ImportResult {
  totalRows: number;
  validRows?: number;
  invalidRows?: number;
  created?: number;
  updated?: number;
  skipped?: number;
  issues: { row: number; field: string; message: string }[];
}
