export function Loading() {
    return (
        <div className="flex justify-center p-8">
            <span className="loading loading-spinner loading-lg text-primary" />
        </div>
    );
}

export function ErrorAlert({ message }: { message: string }) {
    return (
        <div role="alert" className="alert alert-error alert-soft">
            <span>{message}</span>
        </div>
    );
}

// The sv-SE locale gives ISO-style timestamps: 2026-12-04 12:13:24
export const formatDateTime = (isoTimestamp: string) => new Date(isoTimestamp).toLocaleString('sv-SE');

export const formatAmount = (amount: number) => amount.toLocaleString('sv-SE');
