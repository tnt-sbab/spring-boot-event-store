import { useAccountEvents } from '../api/events';

const label: Record<string, string> = {
    AccountOpenedEvent: 'Account opened',
    MoneyDepositedEvent: 'Deposit',
    MoneyWithdrawnEvent: 'Withdrawal',
};

const amountOf = (eventPayload: string): number | undefined => JSON.parse(eventPayload).amount;

export default function Transactions({ accountId }: { accountId: string }) {
    const { data, isPending, error } = useAccountEvents(accountId);

    if (isPending) return <p>Loading…</p>;
    if (error) return <p className="error">{error.message}</p>;

    return (
        <table>
            <thead>
                <tr>
                    <th>#</th>
                    <th>Time</th>
                    <th>Type</th>
                    <th className="number">Amount</th>
                </tr>
            </thead>
            <tbody>
                {[...data].reverse().map((event) => (
                    <tr key={event.revision}>
                        <td>{event.revision}</td>
                        <td>{new Date(event.occurredAt).toLocaleString()}</td>
                        <td>{label[event.name] ?? event.name}</td>
                        <td className="number">{amountOf(event.eventPayload) ?? ''}</td>
                    </tr>
                ))}
            </tbody>
        </table>
    );
}
