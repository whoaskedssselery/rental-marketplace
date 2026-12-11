import { useQuery } from '@tanstack/react-query';
import { api, invalidate } from '../shared/api';
import { requestSchema, STATUS } from '../shared/contracts';
import { useSession } from '../shared/session';
import type { Listing, Page, RentalRequest, User } from '../shared/types';
import { type Field, Form, money, QueryState } from '../shared/ui';

export function RequestForm({
  item,
  onDone,
}: {
  item?: RentalRequest;
  onDone: () => void;
}) {
  const session = useSession((state) => state.session);
  const admin = session?.user.roles.includes('ADMIN');
  const listings = useQuery({
    queryKey: ['active-listings'],
    queryFn: ({ signal }) =>
      api<Listing[]>('/api/listings?activeOnly=true', { signal }),
  });
  const users = useQuery({
    queryKey: ['renter-options'],
    enabled: admin,
    queryFn: async ({ signal }) => {
      const all: User[] = [];
      for (let page = 0; ; page++) {
        const result = await api<Page<User>>(
          `/api/admin/users?size=100&page=${page}`,
          { signal },
        );
        all.push(...result.content.filter((user) => user.enabled));
        if (result.last) return all;
      }
    },
  });
  if (!listings.data || (admin && !users.data))
    return (
      <>
        <QueryState query={listings} />
        {admin && <QueryState query={users} />}
      </>
    );
  const available = [...listings.data];
  if (item && !available.some((listing) => listing.id === item.listingId))
    available.push({
      id: item.listingId,
      title: item.listingTitle,
      pricePerDay: 0,
    } as Listing);
  const fields: Field[] = [
    {
      name: 'requestNumber',
      label: 'Номер (пусто — сгенерируется)',
      maxLength: 100,
    },
    {
      name: 'listingId',
      label: 'Объект',
      type: 'select',
      options: available.map((listing) => [
        listing.id,
        `${listing.title} — ${money(listing.pricePerDay)}/день`,
      ]),
    },
    ...(admin
      ? [
          {
            name: 'renterId',
            label: 'Арендатор',
            type: 'select' as const,
            options: [
              ['', 'Текущий пользователь'],
              ...(users.data ?? []).map(
                (user) => [user.id, user.displayName] as [string, string],
              ),
              ...(item && !users.data?.some((user) => user.id === item.renterId)
                ? [[item.renterId, item.renterName] as [string, string]]
                : []),
            ] as [string, string][],
          },
        ]
      : []),
    { name: 'startDate', label: 'Начало', type: 'date' },
    { name: 'endDate', label: 'Конец', type: 'date' },
    {
      name: 'status',
      label: 'Статус',
      type: 'select',
      options: Object.entries(STATUS),
    },
    { name: 'pickupLocation', label: 'Место выдачи', maxLength: 200 },
    { name: 'tags', label: 'Теги через запятую' },
    {
      name: 'renterComment',
      label: 'Комментарий',
      type: 'textarea',
      maxLength: 1000,
    },
    { name: 'depositPaid', label: 'Залог внесён', type: 'checkbox' },
  ];
  return (
    <Form
      schema={requestSchema}
      fields={fields}
      defaults={{
        requestNumber: item?.requestNumber ?? '',
        listingId: item?.listingId ?? available[0]?.id ?? '',
        renterId: item?.renterId ?? '',
        startDate: item?.startDate ?? '',
        endDate: item?.endDate ?? '',
        status: item?.status ?? 'NEW',
        pickupLocation: item?.pickupLocation ?? '',
        tags: item?.tags.join(', ') ?? '',
        renterComment: item?.renterComment ?? '',
        depositPaid: item?.depositPaid ?? false,
      }}
      onSubmit={async (data) => {
        await api(item ? `/api/requests/${item.id}` : '/api/requests', {
          method: item ? 'PUT' : 'POST',
          body: {
            ...data,
            renterId: data.renterId || item?.renterId || null,
            version: item?.version,
          },
        });
        await invalidate();
        onDone();
      }}
    />
  );
}
