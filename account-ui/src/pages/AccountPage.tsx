import { Link, useParams } from 'react-router-dom';
import { useAccountQuery } from '../generated/graphql';
import MoneyForm from './MoneyForm';
import Transactions from './Transactions';

export default function AccountPage() {
    const { accountId = '' } = useParams();
    const { data, isPending, error } = useAccountQuery({ accountId });

    if (isPending) return <p>Loading…</p>;
    if (error) return <p className="error">{error.message}</p>;
    if (!data.account) return <p>Account not found</p>;

    return (
        <>
            <p>
                <Link to="/">← All accounts</Link>
            </p>
            <dl>
                <dt>Account id</dt>
                <dd>{data.account.accountId}</dd>
                <dt>Balance</dt>
                <dd>{data.account.balance}</dd>
            </dl>

            <h2>Deposit / withdraw</h2>
            <MoneyForm accountId={accountId} />

            <h2>Transactions</h2>
            <Transactions accountId={accountId} />
        </>
    );
}
