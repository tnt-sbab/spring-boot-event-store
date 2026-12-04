import { useAccountEvents } from '../api/events';
import { ErrorAlert, formatAmount, formatDateTime, Loading } from './ui';

const types: Record<string, { label: string; badge: string; sign: string }> = {
    AccountOpenedEvent: { label: 'Account opened', badge: 'badge-info', sign: '' },
    MoneyDepositedEvent: { label: 'Deposit', badge: 'badge-success', sign: '+' },
    MoneyWithdrawnEvent: { label: 'Withdrawal', badge: 'badge-warning', sign: '−' },
};

const amountOf = (eventPayload: string): number | undefined => JSON.parse(eventPayload).amount;

export default function Transactions({ accountId }: { accountId: string }) {
    const { data, isPending, error } = useAccountEvents(accountId);

    if (isPending) return <Loading />;
    if (error) return <ErrorAlert message={error.message} />;

    return (
        <div className="overflow-x-auto">
            <table className="table table-zebra">
                <thead>
                    <tr>
                        <th>#</th>
                        <th>Time</th>
                        <th>Type</th>
                        <th className="text-right">Amount</th>
                    </tr>
                </thead>
                <tbody>
                    {[...data].reverse().map((event) => {
                        const type = types[event.name] ?? { label: event.name, badge: 'badge-ghost', sign: '' };
                        const amount = amountOf(event.eventPayload);
                        return (
                            <tr key={event.revision}>
                                <td className="text-base-content/60">{event.revision}</td>
                                <td>{formatDateTime(event.occurredAt)}</td>
                                <td>
                                    <span className={`badge badge-soft ${type.badge}`}>{type.label}</span>
                                </td>
                                <td className="text-right font-semibold tabular-nums">
                                    {amount !== undefined && `${type.sign}${formatAmount(amount)}`}
                                </td>
                            </tr>
                        );
                    })}
                </tbody>
            </table>
        </div>
    );
}
