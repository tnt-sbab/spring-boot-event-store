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

export const formatAmount = (amount: number) => amount.toLocaleString('sv-SE');
