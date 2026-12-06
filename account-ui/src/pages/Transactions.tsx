import type { AccountQuery, TransactionType } from '../generated/graphql';
import { formatAmount, formatDateTime } from './ui';

type Transaction = NonNullable<AccountQuery['account']>['transactions'][number];

const types: Record<TransactionType, { label: string; badge: string; sign: string }> = {
    DEPOSIT: { label: 'Deposit', badge: 'badge-success', sign: '+' },
    WITHDRAWAL: { label: 'Withdrawal', badge: 'badge-warning', sign: '−' },
};

export default function Transactions({ transactions }: { transactions: Transaction[] }) {
    if (transactions.length === 0) {
        return <p className="text-base-content/60">No transactions yet.</p>;
    }

    const newestFirst = [...transactions].sort((a, b) => b.occurredAt.localeCompare(a.occurredAt));

    return (
        <div className="overflow-x-auto">
            <table className="table table-zebra">
                <thead>
                    <tr>
                        <th>Time</th>
                        <th>Type</th>
                        <th className="text-right">Amount</th>
                    </tr>
                </thead>
                <tbody>
                    {newestFirst.map((transaction, index) => {
                        const type = types[transaction.transactionType];
                        return (
                            <tr key={index}>
                                <td>{formatDateTime(transaction.occurredAt)}</td>
                                <td>
                                    <span className={`badge badge-soft ${type.badge}`}>{type.label}</span>
                                </td>
                                <td className="text-right font-semibold tabular-nums">
                                    {type.sign}
                                    {formatAmount(Math.abs(transaction.amount))}
                                </td>
                            </tr>
                        );
                    })}
                </tbody>
            </table>
        </div>
    );
}
