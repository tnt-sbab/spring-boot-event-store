import { useState, type FormEvent } from 'react';
import { useMoneyCommand } from '../api/commands';
import { ErrorAlert } from './ui';

const DEFAULT_AMOUNT = '100';

interface Props {
    accountId: string;
}

export default function MoneyForm({ accountId }: Props) {
    const [amount, setAmount] = useState(DEFAULT_AMOUNT);
    const deposit = useMoneyCommand(accountId, 'deposit');
    const withdraw = useMoneyCommand(accountId, 'withdraw');

    const busy = deposit.isPending || withdraw.isPending;
    const error = deposit.error ?? withdraw.error;
    const value = Number(amount);
    const valid = Number.isInteger(value) && value > 0;

    const submit = (command: typeof deposit) => (event: FormEvent) => {
        event.preventDefault();
        deposit.reset();
        withdraw.reset();
        command.mutate(value, { onSuccess: () => setAmount(DEFAULT_AMOUNT) });
    };

    return (
        <form className="space-y-3" onSubmit={(e) => e.preventDefault()}>
            <div className="flex flex-wrap gap-2">
                <input
                    className="input input-bordered w-40"
                    type="number"
                    min="0"
                    step="10"
                    placeholder="Amount"
                    value={amount}
                    onChange={(e) => setAmount(e.target.value)}
                    disabled={busy}
                />
                <button className="btn btn-success" onClick={submit(deposit)} disabled={busy || !valid}>
                    {deposit.isPending && <span className="loading loading-spinner loading-sm" />}
                    Deposit
                </button>
                <button className="btn btn-warning" onClick={submit(withdraw)} disabled={busy || !valid}>
                    {withdraw.isPending && <span className="loading loading-spinner loading-sm" />}
                    Withdraw
                </button>
            </div>
            {busy && <p className="text-sm text-base-content/60">Waiting for the account to be updated…</p>}
            {error && <ErrorAlert message={error.message} />}
        </form>
    );
}
