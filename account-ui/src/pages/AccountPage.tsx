import { Link, useParams } from 'react-router-dom';
import { useAccountQuery } from '../generated/graphql';
import AccountEvents from './AccountEvents';
import MoneyForm from './MoneyForm';
import Transactions from './Transactions';
import { ErrorAlert, formatAmount, Loading } from './ui';

export default function AccountPage() {
    const { accountId = '' } = useParams();
    const { data, isPending, error } = useAccountQuery({ accountId });

    if (isPending) return <Loading />;
    if (error) return <ErrorAlert message={error.message} />;
    if (!data.account) return <ErrorAlert message="Account not found" />;

    return (
        <>
            <Link to="/" className="link link-hover text-sm">
                ← All accounts
            </Link>

            <div className="stats w-full bg-base-100 shadow-md">
                <div className="stat">
                    <div className="stat-title">Balance</div>
                    <div className="stat-value text-primary tabular-nums">{formatAmount(data.account.balance)}</div>
                    <div className="stat-desc font-mono">{data.account.accountId}</div>
                </div>
            </div>

            <div className="card bg-base-100 shadow-md">
                <div className="card-body">
                    <h2 className="card-title">Deposit / withdraw</h2>
                    <MoneyForm accountId={accountId} />
                </div>
            </div>

            <div className="card bg-base-100 shadow-md">
                <div className="card-body">
                    <h2 className="card-title">Transactions</h2>
                    <Transactions transactions={data.account.transactions} />
                </div>
            </div>

            <AccountEvents accountId={accountId} />
        </>
    );
}
