import { Link, Route, Routes } from 'react-router-dom';
import AccountListPage from './pages/AccountListPage';
import AccountPage from './pages/AccountPage';

export default function App() {
    return (
        <main>
            <h1>
                <Link to="/">Accounts</Link>
            </h1>
            <Routes>
                <Route path="/" element={<AccountListPage />} />
                <Route path="/accounts/:accountId" element={<AccountPage />} />
            </Routes>
        </main>
    );
}
