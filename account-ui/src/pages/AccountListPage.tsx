import { keepPreviousData } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useOpenAccount } from '../api/commands';
import { useAccountsQuery } from '../generated/graphql';

const PAGE_SIZE = 10;

export default function AccountListPage() {
    const [page, setPage] = useState(0);
    const { data, isPending, error } = useAccountsQuery(
        { page, size: PAGE_SIZE },
        { placeholderData: keepPreviousData }
    );
    const openAccount = useOpenAccount();

    if (isPending) return <p>Loading…</p>;
    if (error) return <p className="error">{error.message}</p>;

    const { accounts, page: pageInfo } = data.accounts;

    return (
        <>
            <button onClick={() => openAccount.mutate()} disabled={openAccount.isPending}>
                {openAccount.isPending ? 'Opening…' : 'Open new account'}
            </button>
            {openAccount.error && <p className="error">{openAccount.error.message}</p>}

            <table>
                <thead>
                    <tr>
                        <th>Account id</th>
                        <th className="number">Balance</th>
                    </tr>
                </thead>
                <tbody>
                    {accounts.map((account) => (
                        <tr key={account.accountId}>
                            <td>
                                <Link to={`/accounts/${account.accountId}`}>{account.accountId}</Link>
                            </td>
                            <td className="number">{account.balance}</td>
                        </tr>
                    ))}
                </tbody>
            </table>

            <div className="pager">
                <button onClick={() => setPage(page - 1)} disabled={!pageInfo.hasPrevious}>
                    Previous
                </button>
                <span>
                    Page {pageInfo.number + 1} of {Math.max(pageInfo.totalPages, 1)}
                </span>
                <button onClick={() => setPage(page + 1)} disabled={!pageInfo.hasNext}>
                    Next
                </button>
            </div>
        </>
    );
}
