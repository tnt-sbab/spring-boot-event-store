import { useState, type FormEvent } from 'react';
import { useMoneyCommand } from '../api/commands';

interface Props {
    accountId: string;
}

export default function MoneyForm({ accountId }: Props) {
    const [amount, setAmount] = useState('');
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
        command.mutate(value, { onSuccess: () => setAmount('') });
    };

    return (
        <form>
            <input
                type="number"
                min="1"
                step="1"
                placeholder="Amount"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                disabled={busy}
            />
            <button type="submit" onClick={submit(deposit)} disabled={busy || !valid}>
                Deposit
            </button>
            <button type="submit" onClick={submit(withdraw)} disabled={busy || !valid}>
                Withdraw
            </button>
            {busy && <span> Waiting for the account to be updated…</span>}
            {error && <p className="error">{error.message}</p>}
        </form>
    );
}
