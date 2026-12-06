import { useState } from 'react';
import { type AccountEvent, useAccountEvents } from '../api/events';
import JsonView from './JsonView';
import { ErrorAlert, Loading } from './ui';

// The payload is a JSON string inside the event, so parse it to show it as nested JSON
const withParsedPayload = ({ eventPayload, ...event }: AccountEvent) => {
    try {
        return { ...event, eventPayload: JSON.parse(eventPayload) };
    } catch {
        return { ...event, eventPayload };
    }
};

function Events({ accountId }: { accountId: string }) {
    const { data, isPending, error } = useAccountEvents(accountId);

    if (isPending) return <Loading />;
    if (error) return <ErrorAlert message={error.message} />;

    return <JsonView value={data.map(withParsedPayload)} />;
}

// Developer help: the raw events of the account from the event store. Only fetched when expanded.
export default function AccountEvents({ accountId }: { accountId: string }) {
    const [open, setOpen] = useState(false);

    return (
        <div className="collapse collapse-arrow bg-base-100 shadow-md">
            <input type="checkbox" checked={open} onChange={(e) => setOpen(e.target.checked)} />
            <div className="collapse-title flex items-center gap-2 font-semibold">
                Raw events
                <span className="badge badge-outline badge-sm">developer</span>
            </div>
            <div className="collapse-content">{open && <Events accountId={accountId} />}</div>
        </div>
    );
}
