import { keepPreviousData } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useOpenAccount } from '../api/commands';
import { useAccountsQuery } from '../generated/graphql';
import { ErrorAlert, formatAmount, Loading } from './ui';

const PAGE_SIZE = 10;

export default function AccountListPage() {
    const [page, setPage] = useState(0);
    const { data, isPending, isPlaceholderData, error } = useAccountsQuery(
        { page, size: PAGE_SIZE },
        { placeholderData: keepPreviousData }
    );
    const openAccount = useOpenAccount();

    if (isPending) return <Loading />;
    if (error) return <ErrorAlert message={error.message} />;

    const { accounts, page: pageInfo } = data.accounts;

    return (
        <div className="card bg-base-100 shadow-md">
            <div className="card-body">
                <div className="flex items-center justify-between">
                    <h1 className="card-title text-2xl">Accounts</h1>
                    <button
                        className="btn btn-primary"
                        onClick={() => openAccount.mutate()}
                        disabled={openAccount.isPending}
                    >
                        {openAccount.isPending && <span className="loading loading-spinner loading-sm" />}
                        {openAccount.isPending ? 'Opening…' : '+ Open account'}
                    </button>
                </div>
                {openAccount.error && <ErrorAlert message={openAccount.error.message} />}

                {accounts.length === 0 ? (
                    <p className="py-8 text-center text-base-content/60">No accounts yet. Open your first one!</p>
                ) : (
                    <div className={`overflow-x-auto transition-opacity ${isPlaceholderData ? 'opacity-50' : ''}`}>
                        <table className="table table-zebra">
                            <thead>
                                <tr>
                                    <th>Account id</th>
                                    <th className="text-right">Balance</th>
                                </tr>
                            </thead>
                            <tbody>
                                {accounts.map((account) => (
                                    <tr key={account.accountId} className="hover:bg-base-200">
                                        <td>
                                            <Link
                                                to={`/accounts/${account.accountId}`}
                                                className="link link-primary font-mono text-sm"
                                            >
                                                {account.accountId}
                                            </Link>
                                        </td>
                                        <td className="text-right font-semibold tabular-nums">
                                            {formatAmount(account.balance)}
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                )}

                <div className="mt-2 flex justify-center">
                    <div className="join">
                        <button
                            className="btn join-item"
                            onClick={() => setPage(page - 1)}
                            disabled={!pageInfo.hasPrevious}
                        >
                            «
                        </button>
                        <span className="btn join-item pointer-events-none">
                            Page {pageInfo.number + 1} of {Math.max(pageInfo.totalPages, 1)}
                        </span>
                        <button className="btn join-item" onClick={() => setPage(page + 1)} disabled={!pageInfo.hasNext}>
                            »
                        </button>
                    </div>
                </div>
            </div>
        </div>
    );
}
