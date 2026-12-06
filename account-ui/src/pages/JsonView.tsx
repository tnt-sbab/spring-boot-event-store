import { Fragment, useState } from 'react';

const tokenPattern =
    /("(?:\\.|[^\\"])*"(?:\s*:)?|\b(?:true|false|null)\b|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)/g;

const tokenClass = (token: string) => {
    if (token.startsWith('"')) return token.endsWith(':') ? 'text-primary' : 'text-success';
    if (token === 'true' || token === 'false' || token === 'null') return 'text-secondary';
    return 'text-warning';
};

// Renders pretty printed, syntax highlighted JSON without using dangerouslySetInnerHTML.
export default function JsonView({ value }: { value: unknown }) {
    const [copied, setCopied] = useState(false);
    const json = JSON.stringify(value, null, 2);
    const parts = json.split(tokenPattern);

    const copy = async () => {
        await navigator.clipboard.writeText(json);
        setCopied(true);
        setTimeout(() => setCopied(false), 1500);
    };

    return (
        <div className="relative">
            <button className="btn btn-xs btn-ghost absolute right-2 top-2" onClick={copy}>
                {copied ? 'Copied' : 'Copy'}
            </button>
            <pre className="overflow-x-auto rounded-box bg-base-200 p-4 text-sm leading-relaxed">
                <code>
                    {parts.map((part, index) =>
                        // split() with a capture group puts the matched tokens at odd indexes
                        index % 2 === 1 ? (
                            <span key={index} className={tokenClass(part)}>
                                {part}
                            </span>
                        ) : (
                            <Fragment key={index}>{part}</Fragment>
                        )
                    )}
                </code>
            </pre>
        </div>
    );
}
