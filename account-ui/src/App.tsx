import { Link, Route, Routes } from 'react-router-dom';
import AccountListPage from './pages/AccountListPage';
import AccountPage from './pages/AccountPage';

export default function App() {
    return (
        <div className="min-h-screen bg-base-200">
            <header className="navbar bg-primary text-primary-content shadow-md">
                <div className="mx-auto flex w-full max-w-4xl px-4">
                    <Link to="/" className="text-xl font-bold tracking-tight">
                        💰 Account Demo
                    </Link>
                </div>
            </header>
            <main className="mx-auto max-w-4xl space-y-6 p-4 py-8">
                <Routes>
                    <Route path="/" element={<AccountListPage />} />
                    <Route path="/accounts/:accountId" element={<AccountPage />} />
                </Routes>
            </main>
        </div>
    );
}
