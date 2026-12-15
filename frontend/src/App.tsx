import { useCallback, useEffect, useMemo, useState, type FormEvent, type ReactNode } from "react";
import {
  Activity,
  ArrowDownRight,
  ArrowRight,
  ArrowUpRight,
  BarChart3,
  Bell,
  CalendarDays,
  Check,
  ChevronLeft,
  ChevronRight,
  CircleDollarSign,
  CreditCard,
  Filter,
  LayoutDashboard,
  LogOut,
  Menu,
  Pencil,
  Plus,
  Receipt,
  RefreshCw,
  Search,
  Send,
  Settings,
  Sparkles,
  Target,
  Trash2,
  TrendingUp,
  Users,
  Wallet,
  X,
  type LucideIcon,
} from "lucide-react";
import { api, ApiError, getStoredToken, storeToken } from "./api";
import {
  categories,
  type Alert,
  type Budget,
  type Category,
  type CategoryBreakdown,
  type Expense,
  type Group,
  type GroupBalances,
  type GroupDetails,
  type Insight,
  type MonthlyTrend,
  type Page,
  type Summary,
  type SharedExpense,
  type UserProfile,
} from "./types";

const categoryLabels: Record<Category, string> = {
  FOOD: "Food & dining",
  TRANSPORT: "Transport",
  SHOPPING: "Shopping",
  BILLS: "Bills",
  ENTERTAINMENT: "Entertainment",
  HEALTH: "Health",
  EDUCATION: "Education",
  TRAVEL: "Travel",
  OTHER: "Other",
};

const categoryColors: Record<Category, string> = {
  FOOD: "#f29b69",
  TRANSPORT: "#6d8fe8",
  SHOPPING: "#c780d6",
  BILLS: "#e5bd51",
  ENTERTAINMENT: "#68b9a2",
  HEALTH: "#e77f82",
  EDUCATION: "#6ea7c9",
  TRAVEL: "#8e88db",
  OTHER: "#9da8a2",
};

const navItems: { id: Page; label: string; icon: LucideIcon }[] = [
  { id: "overview", label: "Overview", icon: LayoutDashboard },
  { id: "expenses", label: "Transactions", icon: Receipt },
  { id: "budgets", label: "Budgets", icon: Target },
  { id: "groups", label: "Shared spaces", icon: Users },
  { id: "analytics", label: "Insights", icon: BarChart3 },
];

const monthNow = () => {
  const date = new Date();
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}`;
};

const today = () => {
  const date = new Date();
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
};

const currency = (amount: number | string | null | undefined) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: 2,
  }).format(Number(amount ?? 0));

const dateLabel = (date: string) =>
  new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric" }).format(new Date(`${date.slice(0, 10)}T00:00:00`));

const monthLabel = (month: string) => {
  const [year, value] = month.split("-").map(Number);
  return new Intl.DateTimeFormat("en-IN", { month: "short", year: "2-digit" }).format(new Date(year, value - 1, 1));
};

function getErrorMessage(error: unknown) {
  return error instanceof Error ? error.message : "Something went wrong. Please try again.";
}

function ProgressBar({ value, tone = "green" }: { value: number; tone?: "green" | "amber" | "red" }) {
  return (
    <div className={`progress-track ${tone}`}>
      <span style={{ width: `${Math.min(Math.max(value, 0), 100)}%` }} />
    </div>
  );
}

function CategoryMark({ category }: { category: Category }) {
  return <span className="category-mark" style={{ backgroundColor: categoryColors[category] }} />;
}

function EmptyState({ icon: Icon, title, detail, action }: { icon: LucideIcon; title: string; detail: string; action?: ReactNode }) {
  return (
    <div className="empty-state">
      <span className="empty-icon"><Icon size={20} /></span>
      <strong>{title}</strong>
      <p>{detail}</p>
      {action}
    </div>
  );
}

function Modal({ title, children, onClose }: { title: string; children: ReactNode; onClose: () => void }) {
  useEffect(() => {
    const handleKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    window.addEventListener("keydown", handleKey);
    return () => window.removeEventListener("keydown", handleKey);
  }, [onClose]);

  return (
    <div className="modal-backdrop" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
      <section className="modal-card" role="dialog" aria-modal="true" aria-label={title}>
        <div className="modal-heading">
          <div>
            <span className="eyebrow">PAISA / YOUR MONEY</span>
            <h2>{title}</h2>
          </div>
          <button className="icon-button" aria-label="Close dialog" onClick={onClose}><X size={18} /></button>
        </div>
        {children}
      </section>
    </div>
  );
}

function ExpenseForm({
  expense,
  busy,
  onCancel,
  onSave,
}: {
  expense?: Expense;
  busy: boolean;
  onCancel: () => void;
  onSave: (payload: { title: string; amount: number; category: Category; description?: string; expenseDate: string }) => void;
}) {
  const [title, setTitle] = useState(expense?.title ?? "");
  const [amount, setAmount] = useState(expense?.amount.toString() ?? "");
  const [category, setCategory] = useState<Category>(expense?.category ?? "FOOD");
  const [description, setDescription] = useState(expense?.description ?? "");
  const [expenseDate, setExpenseDate] = useState(expense?.expenseDate ?? today());

  function submit(event: FormEvent) {
    event.preventDefault();
    onSave({
      title: title.trim(),
      amount: Number(amount),
      category,
      description: description.trim() || undefined,
      expenseDate,
    });
  }

  return (
    <form className="form-stack" onSubmit={submit}>
      <label className="field">
        <span>What was it for?</span>
        <input autoFocus required maxLength={200} value={title} onChange={(event) => setTitle(event.target.value)} placeholder="e.g. Coffee with Maya" />
      </label>
      <div className="form-row">
        <label className="field">
          <span>Amount <small>INR</small></span>
          <div className="input-prefix"><span>₹</span><input required min="0.01" step="0.01" type="number" value={amount} onChange={(event) => setAmount(event.target.value)} placeholder="0.00" /></div>
        </label>
        <label className="field">
          <span>Date</span>
          <input required type="date" value={expenseDate} onChange={(event) => setExpenseDate(event.target.value)} />
        </label>
      </div>
      <label className="field">
        <span>Category</span>
        <select value={category} onChange={(event) => setCategory(event.target.value as Category)}>
          {categories.map((value) => <option key={value} value={value}>{categoryLabels[value]}</option>)}
        </select>
      </label>
      <label className="field">
        <span>Note <small>OPTIONAL</small></span>
        <textarea maxLength={500} rows={3} value={description} onChange={(event) => setDescription(event.target.value)} placeholder="Add a little context…" />
      </label>
      <div className="modal-actions">
        <button type="button" className="button quiet" onClick={onCancel}>Cancel</button>
        <button type="submit" className="button primary" disabled={busy}>{busy ? "Saving…" : expense ? "Save changes" : "Add transaction"}</button>
      </div>
    </form>
  );
}

function BudgetForm({
  budget,
  month,
  busy,
  onCancel,
  onSave,
}: {
  budget?: Budget;
  month: string;
  busy: boolean;
  onCancel: () => void;
  onSave: (payload: { category: Category; monthlyLimit: number; month: string }) => void;
}) {
  const [category, setCategory] = useState<Category>(budget?.category ?? "FOOD");
  const [limit, setLimit] = useState(budget?.monthlyLimit.toString() ?? "");
  const [budgetMonth, setBudgetMonth] = useState(budget?.month ?? month);

  function submit(event: FormEvent) {
    event.preventDefault();
    onSave({ category, monthlyLimit: Number(limit), month: budgetMonth });
  }

  return (
    <form className="form-stack" onSubmit={submit}>
      <label className="field">
        <span>Category</span>
        <select value={category} disabled={Boolean(budget)} onChange={(event) => setCategory(event.target.value as Category)}>
          {categories.map((value) => <option key={value} value={value}>{categoryLabels[value]}</option>)}
        </select>
      </label>
      <div className="form-row">
        <label className="field">
          <span>Monthly limit <small>INR</small></span>
          <div className="input-prefix"><span>₹</span><input required min="0.01" step="0.01" type="number" value={limit} onChange={(event) => setLimit(event.target.value)} placeholder="0.00" /></div>
        </label>
        <label className="field">
          <span>For month</span>
          <input required type="month" disabled={Boolean(budget)} value={budgetMonth} onChange={(event) => setBudgetMonth(event.target.value)} />
        </label>
      </div>
      <div className="modal-actions">
        <button type="button" className="button quiet" onClick={onCancel}>Cancel</button>
        <button type="submit" className="button primary" disabled={busy}>{busy ? "Saving…" : budget ? "Update budget" : "Create budget"}</button>
      </div>
    </form>
  );
}

function AuthScreen({ onAuthenticated }: { onAuthenticated: (token: string) => void }) {
  const [registering, setRegistering] = useState(false);
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError("");
    setBusy(true);
    try {
      if (registering) await api.register(name.trim(), email.trim(), password);
      const result = await api.login(email.trim(), password);
      onAuthenticated(result.token);
    } catch (reason) {
      setError(getErrorMessage(reason));
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="auth-page">
      <div className="auth-intro">
        <a className="brand auth-brand" href="/" aria-label="Paisa home"><span className="brand-symbol">p.</span><span>paisa</span></a>
        <div className="auth-copy">
          <span className="eyebrow">A LITTLE MORE CLARITY</span>
          <h1>Your money,<br /><em>in perspective.</em></h1>
          <p>Everyday spending, shared plans, and the small choices that add up — all in one calm place.</p>
          <div className="auth-note"><span className="note-dot" /><span>Your financial data stays yours.<br /><small>Private by design. Built for your everyday.</small></span></div>
        </div>
        <span className="auth-orbit orbit-one" /><span className="auth-orbit orbit-two" />
        <div className="auth-footer">MADE FOR MINDFUL MONEY MOMENTS <span>·</span> INR</div>
      </div>
      <section className="auth-panel">
        <div className="auth-form-wrap">
          <span className="eyebrow">{registering ? "START FRESH" : "WELCOME BACK"}</span>
          <h2>{registering ? "Create your account" : "Sign in to paisa"}</h2>
          <p className="muted">{registering ? "A clearer picture starts with one small step." : "Pick up right where you left off."}</p>
          <form className="form-stack auth-form" onSubmit={submit}>
            {registering && <label className="field"><span>Your name</span><input autoFocus required minLength={2} maxLength={100} value={name} onChange={(event) => setName(event.target.value)} placeholder="How should we call you?" /></label>}
            <label className="field"><span>Email address</span><input autoFocus={!registering} required type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} placeholder="you@example.com" /></label>
            <label className="field"><span>Password</span><input required minLength={8} type="password" autoComplete={registering ? "new-password" : "current-password"} value={password} onChange={(event) => setPassword(event.target.value)} placeholder="At least 8 characters" /></label>
            {error && <div role="alert" className="inline-error">{error}</div>}
            <button type="submit" className="button primary auth-submit" disabled={busy}>{busy ? "One moment…" : registering ? "Create account" : "Sign in"} <ArrowRight size={17} /></button>
          </form>
          <p className="auth-switch">{registering ? "Already have an account?" : "New around here?"} <button type="button" onClick={() => { setError(""); setRegistering(!registering); }}>{registering ? "Sign in instead" : "Create an account"}</button></p>
          <div className="auth-privacy"><CreditCard size={15} /> No bank connection. No surprises. Just a better view.</div>
        </div>
      </section>
    </main>
  );
}

function App() {
  const [token, setToken] = useState<string | null>(() => getStoredToken());
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [page, setPage] = useState<Page>("overview");
  const [month, setMonth] = useState(monthNow);
  const [summary, setSummary] = useState<Summary | null>(null);
  const [expenses, setExpenses] = useState<Expense[]>([]);
  const [recentExpenses, setRecentExpenses] = useState<Expense[]>([]);
  const [expenseTotal, setExpenseTotal] = useState(0);
  const [expensePages, setExpensePages] = useState(0);
  const [expensePage, setExpensePage] = useState(0);
  const [categoriesData, setCategoriesData] = useState<CategoryBreakdown[]>([]);
  const [monthlyData, setMonthlyData] = useState<MonthlyTrend[]>([]);
  const [budgets, setBudgets] = useState<Budget[]>([]);
  const [alerts, setAlerts] = useState<Alert[]>([]);
  const [groups, setGroups] = useState<Group[]>([]);
  const [insights, setInsights] = useState<Insight[]>([]);
  const [selectedGroupId, setSelectedGroupId] = useState("");
  const [groupDetails, setGroupDetails] = useState<GroupDetails | null>(null);
  const [groupExpenses, setGroupExpenses] = useState<SharedExpense[]>([]);
  const [groupBalances, setGroupBalances] = useState<GroupBalances | null>(null);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [mobileNavOpen, setMobileNavOpen] = useState(false);
  const [search, setSearch] = useState("");
  const [categoryFilter, setCategoryFilter] = useState("ALL");
  const [toast, setToast] = useState("");
  const [modal, setModal] = useState<ReactNode>(null);

  const notify = useCallback((message: string) => setToast(message), []);
  const logout = useCallback(() => {
    storeToken(null);
    setToken(null);
    setProfile(null);
    setSummary(null);
    setExpenses([]);
    setRecentExpenses([]);
    setExpenseTotal(0);
    setExpensePages(0);
    setExpensePage(0);
    setBudgets([]);
    setAlerts([]);
    setGroups([]);
    setInsights([]);
    setPage("overview");
  }, []);

  const refresh = useCallback(async () => {
    setLoading(true);
    const results = await Promise.allSettled([
      api.summary(month),
      api.expenses(expensePage),
      api.categories(month),
      api.monthly(6),
      api.budgets(month),
      api.alerts(),
      api.groups(),
      api.insights(),
    ]);

    if (results.some((result) => result.status === "rejected" && result.reason instanceof ApiError && result.reason.status === 401)) {
      logout();
      notify("Your session has ended. Sign in again to continue.");
      setLoading(false);
      return;
    }

    const [summaryResult, expensesResult, categoriesResult, monthlyResult, budgetsResult, alertsResult, groupsResult, insightsResult] = results;
    if (summaryResult.status === "fulfilled") setSummary(summaryResult.value);
    if (expensesResult.status === "fulfilled") {
      setExpenses(expensesResult.value.content);
      setExpenseTotal(expensesResult.value.totalElements);
      setExpensePages(expensesResult.value.totalPages);
      if (expensePage >= expensesResult.value.totalPages && expensesResult.value.totalPages > 0) {
        setExpensePage(expensesResult.value.totalPages - 1);
      }
      if (expensePage === 0) setRecentExpenses(expensesResult.value.content);
      else void api.expenses(0).then((result) => setRecentExpenses(result.content)).catch((error: unknown) => {
        if (error instanceof ApiError && error.status === 401) {
          logout();
          notify("Your session has ended. Sign in again to continue.");
        } else {
          notify(`Could not load recent transactions: ${getErrorMessage(error)}`);
        }
      });
    }
    if (categoriesResult.status === "fulfilled") setCategoriesData(categoriesResult.value);
    if (monthlyResult.status === "fulfilled") setMonthlyData(monthlyResult.value);
    if (budgetsResult.status === "fulfilled") setBudgets(budgetsResult.value);
    if (alertsResult.status === "fulfilled") setAlerts(alertsResult.value);
    if (groupsResult.status === "fulfilled") {
      setGroups(groupsResult.value);
      setSelectedGroupId((current) => current && groupsResult.value.some((group) => group.id === current) ? current : groupsResult.value[0]?.id ?? "");
    }
    if (insightsResult.status === "fulfilled") setInsights(insightsResult.value.content);

    const failures = results.filter((result) => result.status === "rejected").length;
    if (failures === results.length) notify("The API is unavailable. Start the services and refresh.");
    else if (failures > 0) notify("Some sections couldn't load. Check that all services are healthy.");
    setLoading(false);
  }, [expensePage, logout, month, notify]);

  useEffect(() => {
    if (token) void refresh();
  }, [token, refresh]);

  useEffect(() => {
    if (!token) return;
    api.profile().then(setProfile).catch((error: unknown) => {
      if (error instanceof ApiError && error.status === 401) {
        logout();
        notify("Your session has ended. Sign in again to continue.");
      } else {
        notify(getErrorMessage(error));
      }
    });
  }, [logout, notify, token]);

  useEffect(() => {
    if (!token || !selectedGroupId) {
      setGroupDetails(null);
      setGroupExpenses([]);
      setGroupBalances(null);
      return;
    }
    let active = true;
    Promise.allSettled([
      api.group(selectedGroupId),
      api.groupExpenses(selectedGroupId),
      api.groupBalances(selectedGroupId),
    ]).then(([details, groupExpenseResult, balances]) => {
      if (!active) return;
      if (details.status === "fulfilled") setGroupDetails(details.value);
      if (groupExpenseResult.status === "fulfilled") setGroupExpenses(groupExpenseResult.value);
      if (balances.status === "fulfilled") setGroupBalances(balances.value);
      const failed = [details, groupExpenseResult, balances].find((result) => result.status === "rejected");
      if (failed?.status === "rejected") {
        if (failed.reason instanceof ApiError && failed.reason.status === 401) {
          logout();
          notify("Your session has ended. Sign in again to continue.");
        } else {
          notify(`Could not load shared-space details: ${getErrorMessage(failed.reason)}`);
        }
      }
    });
    return () => { active = false; };
  }, [logout, notify, selectedGroupId, token]);

  useEffect(() => {
    if (!toast) return;
    const timer = window.setTimeout(() => setToast(""), 4200);
    return () => window.clearTimeout(timer);
  }, [toast]);

  const unreadCount = alerts.filter((alert) => !alert.isRead).length;
  const filteredExpenses = useMemo(() => expenses.filter((expense) => {
    const matchesText = `${expense.title} ${expense.description ?? ""}`.toLowerCase().includes(search.toLowerCase());
    const matchesCategory = categoryFilter === "ALL" || expense.category === categoryFilter;
    return matchesText && matchesCategory;
  }), [categoryFilter, expenses, search]);

  async function runAction(action: () => Promise<unknown>, successMessage: string, reload = true): Promise<boolean> {
    setBusy(true);
    try {
      await action();
      notify(successMessage);
      if (reload) {
        await refresh();
        if (selectedGroupId) {
          const [details, groupExpenseResult, balances] = await Promise.allSettled([
            api.group(selectedGroupId),
            api.groupExpenses(selectedGroupId),
            api.groupBalances(selectedGroupId),
          ]);
          if (details.status === "fulfilled") setGroupDetails(details.value);
          if (groupExpenseResult.status === "fulfilled") setGroupExpenses(groupExpenseResult.value);
          if (balances.status === "fulfilled") setGroupBalances(balances.value);
          const failed = [details, groupExpenseResult, balances].find((result) => result.status === "rejected");
          if (failed?.status === "rejected") {
            if (failed.reason instanceof ApiError && failed.reason.status === 401) {
              logout();
              notify("Your session has ended. Sign in again to continue.");
            } else {
              notify(`Shared-space refresh failed: ${getErrorMessage(failed.reason)}`);
            }
          }
        }
      }
      return true;
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        logout();
        notify("Your session has ended. Sign in again to continue.");
      } else {
        notify(getErrorMessage(error));
      }
      return false;
    } finally {
      setBusy(false);
    }
  }

  function openExpenseForm(expense?: Expense) {
    setModal(
      <Modal title={expense ? "Edit transaction" : "Add a transaction"} onClose={() => setModal(null)}>
        <ExpenseForm
          expense={expense}
          busy={busy}
          onCancel={() => setModal(null)}
          onSave={(payload) => void runAction(
            () => expense ? api.updateExpense(expense.id, payload) : api.createExpense(payload),
            expense ? "Transaction updated." : "Transaction added.",
          ).then((saved) => saved && setModal(null))}
        />
      </Modal>,
    );
  }

  function openBudgetForm(budget?: Budget) {
    setModal(
      <Modal title={budget ? "Adjust your budget" : "Set a monthly budget"} onClose={() => setModal(null)}>
        <BudgetForm
          budget={budget}
          month={month}
          busy={busy}
          onCancel={() => setModal(null)}
          onSave={(payload) => void runAction(
            () => budget ? api.updateBudget(budget.id, payload.monthlyLimit) : api.createBudget(payload),
            budget ? "Budget updated." : "Budget created.",
          ).then((saved) => saved && setModal(null))}
        />
      </Modal>,
    );
  }

  async function createInsight() {
    await runAction(async () => {
      const newInsight = await api.generateInsight(month);
      setInsights((current) => [newInsight, ...current]);
    }, "Your spending insight is ready.", false);
  }

  if (!token) return <AuthScreen onAuthenticated={(value) => { storeToken(value); setToken(value); }} />;
  if (!profile) return <div className="app-loading"><span className="brand-symbol">p.</span><span>Getting your money in focus…</span></div>;

  const monthExpenses = recentExpenses.filter((expense) => expense.expenseDate.startsWith(month));
  const monthSpend = summary?.totalExpenses ?? monthExpenses.reduce((total, expense) => total + Number(expense.amount), 0);
  const totalBudget = budgets.reduce((total, budget) => total + Number(budget.monthlyLimit), 0);
  const budgetUsed = budgets.reduce((total, budget) => total + Number(budget.currentSpent), 0);
  const budgetPercent = totalBudget > 0 ? Math.min((budgetUsed / totalBudget) * 100, 100) : 0;

  function navigate(next: Page) {
    setPage(next);
    setMobileNavOpen(false);
  }

  const pageTitles: Record<Page, { title: string; subtitle: string }> = {
    overview: { title: "Your money, at a glance.", subtitle: "A little clarity for the month ahead." },
    expenses: { title: "Everyday spending.", subtitle: "All the little things, in one place." },
    budgets: { title: "Room to breathe.", subtitle: "Set a gentle limit. Stay in the know." },
    groups: { title: "Better, together.", subtitle: "Shared tabs, clear splits, no awkward math." },
    analytics: { title: "The bigger picture.", subtitle: "Patterns worth paying attention to." },
    alerts: { title: "A little heads-up.", subtitle: "Important moments from your budgets." },
    profile: { title: "Your account.", subtitle: "The details behind your paisa space." },
  };

  return (
    <div className="app-shell">
      <aside className={`sidebar ${mobileNavOpen ? "open" : ""}`}>
        <a className="brand" href="#" onClick={(event) => { event.preventDefault(); navigate("overview"); }}>
          <span className="brand-symbol">p.</span><span>paisa</span>
          <span className="brand-spark">✳</span>
        </a>
        <div className="workspace-label">YOUR SPACE <span>·</span> PERSONAL</div>
        <nav className="primary-nav" aria-label="Main navigation">
          {navItems.map(({ id, label, icon: Icon }) => (
            <button key={id} className={`nav-item ${page === id ? "active" : ""}`} onClick={() => navigate(id)}>
              <Icon size={18} strokeWidth={1.8} /><span>{label}</span>
              {id === "budgets" && budgets.length > 0 && <span className="nav-count">{budgets.length}</span>}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <button className={`nav-item ${page === "alerts" ? "active" : ""}`} onClick={() => navigate("alerts")}>
            <Bell size={18} strokeWidth={1.8} /><span>Notifications</span>
            {unreadCount > 0 && <span className="nav-count alert-count">{unreadCount}</span>}
          </button>
          <button className={`nav-item ${page === "profile" ? "active" : ""}`} onClick={() => navigate("profile")}>
            <Settings size={18} strokeWidth={1.8} /><span>Account settings</span>
          </button>
          <div className="sidebar-profile">
            <span className="avatar">{profile.fullName.trim().slice(0, 1).toUpperCase()}</span>
            <span className="profile-caption"><strong>{profile.fullName}</strong><small>Personal space</small></span>
            <button className="logout-button" aria-label="Sign out" title="Sign out" onClick={() => logout()}><LogOut size={16} /></button>
          </div>
          <div className="sidebar-footnote">SMALL STEPS. CLEARER DAYS.</div>
        </div>
      </aside>

      <main className="main-area">
        <header className="topbar">
          <button className="mobile-menu icon-button" aria-label="Open navigation" onClick={() => setMobileNavOpen(!mobileNavOpen)}><Menu size={19} /></button>
          <div className="breadcrumb"><span>MY SPACE</span><ChevronRight size={13} /><strong>{pageTitles[page].title.replace(".", "").toUpperCase()}</strong></div>
          <div className="topbar-actions">
            <label className="month-picker"><CalendarDays size={15} /><input type="month" value={month} onChange={(event) => event.target.value && setMonth(event.target.value)} /></label>
            <button className="topbar-bell icon-button" aria-label="View notifications" onClick={() => navigate("alerts")}><Bell size={18} />{unreadCount > 0 && <i />}</button>
            <button className="avatar top-avatar" aria-label="Account settings" onClick={() => navigate("profile")}>{profile.fullName.trim().slice(0, 1).toUpperCase()}</button>
          </div>
        </header>

        <div className="page-wrap">
          <div className="page-heading">
            <div>
              <span className="eyebrow">{monthLabel(month).toUpperCase()} / A FRESH PERSPECTIVE</span>
              <h1>{pageTitles[page].title}</h1>
              <p>{pageTitles[page].subtitle}</p>
            </div>
            <div className="heading-actions">
              <button className="button quiet refresh-button" onClick={() => void refresh()} disabled={loading}><RefreshCw size={15} className={loading ? "spin" : ""} /> Refresh</button>
              {page === "expenses" && <button className="button primary" onClick={() => openExpenseForm()}><Plus size={16} /> Add expense</button>}
              {page === "budgets" && <button className="button primary" onClick={() => openBudgetForm()}><Plus size={16} /> New budget</button>}
              {page === "groups" && <button className="button primary" onClick={() => setModal(<CreateGroupModal busy={busy} onClose={() => setModal(null)} onSave={(name) => void runAction(() => api.createGroup(name), "Shared space created.").then(() => setModal(null))} />)}><Plus size={16} /> New space</button>}
            </div>
          </div>

          {page === "overview" && (
            <Overview
              profile={profile}
              month={month}
              monthSpend={monthSpend}
              summary={summary}
              expenses={monthExpenses}
              categories={categoriesData}
              monthly={monthlyData}
              budgets={budgets}
              totalBudget={totalBudget}
              budgetUsed={budgetUsed}
              budgetPercent={budgetPercent}
              alerts={alerts}
              insights={insights}
              navigate={navigate}
              onAddExpense={() => openExpenseForm()}
              onGenerateInsight={() => void createInsight()}
              onCreateBudget={() => openBudgetForm()}
              busy={busy}
            />
          )}

          {page === "expenses" && (
            <ExpensesPage
              expenses={filteredExpenses}
              totalCount={expenseTotal}
              currentPage={expensePage}
              totalPages={expensePages}
              onPageChange={setExpensePage}
              search={search}
              categoryFilter={categoryFilter}
              onSearch={setSearch}
              onCategory={setCategoryFilter}
              onAdd={() => openExpenseForm()}
              onEdit={openExpenseForm}
              onDelete={(expense) => window.confirm(`Remove "${expense.title}"? This can't be undone.`) && void runAction(() => api.deleteExpense(expense.id), "Transaction removed.")}
            />
          )}

          {page === "budgets" && (
            <BudgetsPage
              budgets={budgets}
              month={month}
              onAdd={() => openBudgetForm()}
              onEdit={openBudgetForm}
              onDelete={(budget) => window.confirm(`Delete your ${categoryLabels[budget.category]} budget?`) && void runAction(() => api.deleteBudget(budget.id), "Budget deleted.")}
            />
          )}

          {page === "groups" && (
            <GroupsPage
              groups={groups}
              selectedId={selectedGroupId}
              details={groupDetails}
              expenses={groupExpenses}
              balances={groupBalances}
              userId={profile.id}
              busy={busy}
              onSelect={setSelectedGroupId}
              onCreate={() => setModal(<CreateGroupModal busy={busy} onClose={() => setModal(null)} onSave={(name) => void runAction(() => api.createGroup(name), "Shared space created.").then((saved) => saved && setModal(null))} />)}
              onAddMember={(id, memberId) => void runAction(() => api.addGroupMember(id, memberId), "Member added.")}
              onAddExpense={(group) => setModal(<SharedExpenseModal
                group={group}
                busy={busy}
                onClose={() => setModal(null)}
                onSave={(payload) => void runAction(() => api.createSharedExpense(group.id, payload), "Shared expense added.").then((saved) => saved && setModal(null))}
              />)}
            />
          )}

          {page === "analytics" && (
            <AnalyticsPage
              month={month}
              summary={summary}
              categories={categoriesData}
              monthly={monthlyData}
              insights={insights}
              busy={busy}
              onGenerate={() => void createInsight()}
            />
          )}

          {page === "alerts" && (
            <AlertsPage alerts={alerts} onMarkRead={(id) => void runAction(() => api.markAlertRead(id), "Marked as read.")} />
          )}

          {page === "profile" && (
            <ProfilePage profile={profile} busy={busy} onSave={(fullName) => void runAction(async () => {
              const next = await api.updateProfile(fullName);
              setProfile(next);
            }, "Your profile is up to date.", false)} onLogout={logout} />
          )}

          <footer className="page-footer"><span>MADE FOR MINDFUL MONEY MOMENTS</span><span>YOUR DATA, YOUR PACE <b>✳</b></span></footer>
        </div>
      </main>
      {mobileNavOpen && <button className="mobile-scrim" aria-label="Close navigation" onClick={() => setMobileNavOpen(false)} />}
      {modal}
      {toast && <div role="status" className={`toast ${toast.includes("couldn't") || toast.includes("unavailable") || toast.includes("ended") ? "toast-warn" : ""}`}><span className="toast-mark"><Check size={14} /></span>{toast}<button aria-label="Dismiss notification" onClick={() => setToast("")}><X size={15} /></button></div>}
    </div>
  );
}

function Overview({
  profile,
  month,
  monthSpend,
  summary,
  expenses,
  categories: breakdown,
  monthly,
  budgets,
  totalBudget,
  budgetUsed,
  budgetPercent,
  alerts,
  insights,
  navigate,
  onAddExpense,
  onGenerateInsight,
  onCreateBudget,
  busy,
}: {
  profile: UserProfile;
  month: string;
  monthSpend: number;
  summary: Summary | null;
  expenses: Expense[];
  categories: CategoryBreakdown[];
  monthly: MonthlyTrend[];
  budgets: Budget[];
  totalBudget: number;
  budgetUsed: number;
  budgetPercent: number;
  alerts: Alert[];
  insights: Insight[];
  navigate: (page: Page) => void;
  onAddExpense: () => void;
  onGenerateInsight: () => void;
  onCreateBudget: () => void;
  busy: boolean;
}) {
  const previous = summary?.previousMonthComparison;
  const trend = monthly.length > 1 ? monthly[monthly.length - 1].totalAmount - monthly[monthly.length - 2].totalAmount : 0;
  const maxTrend = Math.max(...monthly.map((item) => item.totalAmount), 1);
  const recent = [...expenses].sort((a, b) => b.expenseDate.localeCompare(a.expenseDate)).slice(0, 5);
  const unread = alerts.filter((alert) => !alert.isRead).slice(0, 2);

  return (
    <div className="content-grid">
      <section className="hero-card">
        <div className="hero-topline"><span><span className="hero-live-dot" /> YOUR MONTH, SO FAR</span><span>{monthLabel(month).toUpperCase()}</span></div>
        <div className="hero-copy">
          <div>
            <h2>Hey {profile.fullName.split(" ")[0]},<br /><em>you’re finding your rhythm.</em></h2>
            <p>A little awareness goes a long way. Here’s where things stand.</p>
          </div>
          <div className="hero-total">
            <span>YOU’VE SPENT</span>
            <strong>{currency(monthSpend)}</strong>
            <small>{summary?.transactionCount ?? expenses.length} thoughtful little moments</small>
          </div>
        </div>
        <div className="hero-bottom">
          <span>{previous ? <><b className={previous.spendingDirection === "DECREASED" ? "positive" : "neutral"}>{previous.spendingDirection === "DECREASED" ? "↓" : previous.spendingDirection === "INCREASED" ? "↑" : "·"} {Math.abs(Number(previous.percentageChange)).toFixed(0)}%</b> from {monthLabel(previous.previousMonth)}</> : "A new month is a fresh start."}</span>
          <button className="hero-link" onClick={() => navigate("analytics")}>See the bigger picture <ArrowRight size={15} /></button>
        </div>
        <span className="hero-decoration hero-decoration-one" /><span className="hero-decoration hero-decoration-two" />
      </section>

      <section className="metric-row">
        <article className="metric-card">
          <div className="metric-icon mint"><Wallet size={17} /></div>
          <span className="metric-label">MONTHLY BUDGET</span>
          <strong>{totalBudget ? currency(totalBudget) : "Not set yet"}</strong>
          <small>{totalBudget ? `${currency(Math.max(totalBudget - budgetUsed, 0))} left to work with` : "Give your spending a soft boundary"}</small>
          {totalBudget > 0 && <ProgressBar value={budgetPercent} tone={budgetPercent > 90 ? "red" : budgetPercent > 70 ? "amber" : "green"} />}
          {!totalBudget && <button className="text-link" onClick={onCreateBudget}>Set a budget <ArrowRight size={13} /></button>}
        </article>
        <article className="metric-card">
          <div className="metric-icon lavender"><Activity size={17} /></div>
          <span className="metric-label">DAILY AVERAGE</span>
          <strong>{currency(summary?.averageDailySpending ?? 0)}</strong>
          <small>Across {summary?.transactionCount ?? expenses.length} transactions this month</small>
          <span className="metric-foot"><span className="metric-mini-dot" /> Keeping track, not keeping score.</span>
        </article>
        <article className="metric-card">
          <div className="metric-icon peach"><TrendingUp size={17} /></div>
          <span className="metric-label">MONTH-ON-MONTH</span>
          <strong>{previous ? `${previous.spendingDirection === "DECREASED" ? "−" : previous.spendingDirection === "INCREASED" ? "+" : ""}${Math.abs(Number(previous.percentageChange)).toFixed(0)}%` : "—"}</strong>
          <small>{previous ? `${previous.spendingDirection.toLowerCase()} from ${monthLabel(previous.previousMonth)}` : "More history makes this clearer"}</small>
          <span className="metric-foot">{trend <= 0 ? <ArrowDownRight size={14} className="positive" /> : <ArrowUpRight size={14} className="neutral" />} {trend === 0 ? "Your trend is taking shape" : `${currency(Math.abs(trend))} vs last month`}</span>
        </article>
      </section>

      <section className="panel trend-panel">
        <div className="panel-heading">
          <div><span className="eyebrow">A LITTLE CONTEXT</span><h3>Your spending rhythm</h3></div>
          <button className="text-link" onClick={() => navigate("analytics")}>Full report <ArrowRight size={14} /></button>
        </div>
        {monthly.length > 0 ? (
          <div className="trend-chart" role="img" aria-label="Monthly spending trend">
            {monthly.map((item, index) => (
              <div className="trend-column" key={item.month}>
                <span className="trend-value">{currency(item.totalAmount)}</span>
                <div className="trend-bar-wrap"><span className={`trend-bar ${index === monthly.length - 1 ? "current" : ""}`} style={{ height: `${Math.max((item.totalAmount / maxTrend) * 100, 4)}%` }} /></div>
                <span className="trend-month">{monthLabel(item.month)}</span>
              </div>
            ))}
          </div>
        ) : <EmptyState icon={BarChart3} title="Your rhythm will show up here" detail="Add a few expenses and we’ll make sense of the pattern." action={<button className="button quiet small" onClick={onAddExpense}>Add first expense</button>} />}
        <div className="chart-caption"><span><i className="legend-dot" /> MONTHLY SPENDING</span><span>INR <b>·</b> LAST {monthly.length || 6} MONTHS</span></div>
      </section>

      <section className="panel category-panel">
        <div className="panel-heading">
          <div><span className="eyebrow">WHERE IT GOES</span><h3>Spending by category</h3></div>
          <button className="round-arrow" aria-label="View analytics" onClick={() => navigate("analytics")}><ArrowRight size={16} /></button>
        </div>
        {breakdown.length > 0 ? (
          <div className="category-list">
            {breakdown.slice(0, 5).map((item) => (
              <div className="category-item" key={item.category}>
                <CategoryMark category={item.category} />
                <span className="category-name">{categoryLabels[item.category]}</span>
                <span className="category-percent">{Number(item.percentage).toFixed(0)}%</span>
                <strong>{currency(item.totalAmount)}</strong>
                <ProgressBar value={item.percentage} />
              </div>
            ))}
          </div>
        ) : <EmptyState icon={CircleDollarSign} title="No categories just yet" detail="Your expenses will make this chart feel like yours." />}
      </section>

      <section className="panel recent-panel">
        <div className="panel-heading">
          <div><span className="eyebrow">THE LATEST</span><h3>Recent transactions</h3></div>
          <button className="text-link" onClick={() => navigate("expenses")}>See all <ArrowRight size={14} /></button>
        </div>
        {recent.length > 0 ? <div className="recent-list">
          {recent.map((expense) => <div className="recent-item" key={expense.id}>
            <span className="recent-mark"><CategoryMark category={expense.category} /></span>
            <span className="recent-title"><strong>{expense.title}</strong><small>{categoryLabels[expense.category]} <i>·</i> {dateLabel(expense.expenseDate)}</small></span>
            <strong className="recent-amount">−{currency(expense.amount)}</strong>
          </div>)}
        </div> : <EmptyState icon={Receipt} title="A clean slate" detail="Add your first expense when you're ready." action={<button className="button quiet small" onClick={onAddExpense}><Plus size={14} /> Add expense</button>} />}
      </section>

      <section className="insight-card">
        <div className="insight-decoration">✳</div>
        <span className="eyebrow">A MOMENT TO REFLECT</span>
        <h3>A little insight,<br /><em>a lot more perspective.</em></h3>
        <p>{insights[0]?.insightText ?? "A thoughtful look at your spending can help the next month feel a little more intentional."}</p>
        <button className="button dark" disabled={busy} onClick={onGenerateInsight}><Sparkles size={15} /> {busy ? "Thinking…" : "Get a monthly insight"}</button>
        <small>AI-powered · Uses this month’s spending summary</small>
      </section>

      <section className="panel budget-panel">
        <div className="panel-heading">
          <div><span className="eyebrow">GENTLE GUARDRAILS</span><h3>Budget check-in</h3></div>
          <button className="round-arrow" aria-label="View budgets" onClick={() => navigate("budgets")}><ArrowRight size={16} /></button>
        </div>
        {budgets.length > 0 ? <div className="budget-list">
          {budgets.slice(0, 3).map((budget) => {
            const percentage = Number(budget.percentageUsed);
            return <div className="budget-item" key={budget.id}>
              <div className="budget-item-top"><span><CategoryMark category={budget.category} />{categoryLabels[budget.category]}</span><b>{currency(budget.currentSpent)} <small>of {currency(budget.monthlyLimit)}</small></b></div>
              <ProgressBar value={percentage} tone={percentage >= 100 ? "red" : percentage >= 80 ? "amber" : "green"} />
              <span className="budget-percent">{percentage.toFixed(0)}% used</span>
            </div>;
          })}
        </div> : <EmptyState icon={Target} title="Make room for what matters" detail="A budget is just a helpful little nudge, not a rulebook." action={<button className="text-link" onClick={onCreateBudget}>Set your first budget <ArrowRight size={13} /></button>} />}
      </section>

      <section className="alert-strip">
        <span className="alert-strip-icon"><Bell size={16} /></span>
        <div><strong>{unread.length > 0 ? unread[0].message : "You’re all caught up."}</strong><small>{unread.length > 0 ? `${unread.length} unread update${unread.length > 1 ? "s" : ""} from your budget check-ins` : "Any budget updates will find their way here."}</small></div>
        <button className="text-link" onClick={() => navigate("alerts")}>View updates <ArrowRight size={13} /></button>
      </section>
    </div>
  );
}

function ExpensesPage({
  expenses,
  totalCount,
  currentPage,
  totalPages,
  onPageChange,
  search,
  categoryFilter,
  onSearch,
  onCategory,
  onAdd,
  onEdit,
  onDelete,
}: {
  expenses: Expense[];
  totalCount: number;
  currentPage: number;
  totalPages: number;
  onPageChange: (page: number) => void;
  search: string;
  categoryFilter: string;
  onSearch: (value: string) => void;
  onCategory: (value: string) => void;
  onAdd: () => void;
  onEdit: (expense: Expense) => void;
  onDelete: (expense: Expense) => void;
}) {
  const total = expenses.reduce((sum, expense) => sum + Number(expense.amount), 0);
  const isFiltered = Boolean(search) || categoryFilter !== "ALL";
  return (
    <div className="stack-layout">
      <section className="stat-banner"><div className="stat-banner-icon"><Receipt size={19} /></div><div><span>{isFiltered ? `${expenses.length} MATCHING TRANSACTIONS ON THIS PAGE` : `PAGE ${currentPage + 1} OF ${Math.max(totalPages, 1)} · ${totalCount} TOTAL TRANSACTIONS`}</span><strong>{currency(total)}</strong><small>Combined total for the visible transactions</small></div><div className="stat-banner-note">Small entries<br /><em>add up to clarity.</em></div></section>
      <section className="panel table-panel">
        <div className="table-toolbar">
          <div><span className="eyebrow">YOUR TRANSACTION LIST</span><h3>All transactions</h3></div>
          <div className="toolbar-controls">
            <label className="search-field"><Search size={15} /><input aria-label="Search transactions on this page" value={search} onChange={(event) => onSearch(event.target.value)} placeholder="Search this page…" /></label>
            <label className="select-filter"><span className="sr-only">Filter by category</span><Filter size={14} /><select value={categoryFilter} onChange={(event) => onCategory(event.target.value)}><option value="ALL">All categories</option>{categories.map((category) => <option key={category} value={category}>{categoryLabels[category]}</option>)}</select></label>
          </div>
        </div>
        {expenses.length > 0 ? <div className="transaction-table-wrap"><table className="transaction-table">
          <thead><tr><th>TRANSACTION</th><th>CATEGORY</th><th>DATE</th><th>AMOUNT</th><th><span className="sr-only">Actions</span></th></tr></thead>
          <tbody>{expenses.map((expense) => <tr key={expense.id}>
            <td><div className="table-expense-title"><span className="table-category-mark"><CategoryMark category={expense.category} /></span><span><strong>{expense.title}</strong><small>{expense.description || categoryLabels[expense.category]}</small></span></div></td>
            <td><span className="pill-category"><CategoryMark category={expense.category} />{categoryLabels[expense.category]}</span></td>
            <td className="table-date">{dateLabel(expense.expenseDate)}</td>
            <td className="table-amount">−{currency(expense.amount)}</td>
            <td><div className="row-actions"><button title="Edit transaction" aria-label={`Edit ${expense.title}`} className="icon-button subtle" onClick={() => onEdit(expense)}><Pencil size={15} /></button><button title="Delete transaction" aria-label={`Delete ${expense.title}`} className="icon-button subtle danger" onClick={() => onDelete(expense)}><Trash2 size={15} /></button></div></td>
          </tr>)}</tbody>
        </table></div> : <EmptyState icon={Search} title="Nothing found in this corner" detail={search || categoryFilter !== "ALL" ? "Try a different search or category." : "Once you add an expense, it will show up here."} action={!search && categoryFilter === "ALL" ? <button className="button quiet small" onClick={onAdd}><Plus size={14} /> Add expense</button> : undefined} />}
        {totalPages > 1 && <div className="pagination-controls"><span>Page {currentPage + 1} of {totalPages}</span><div><button className="button quiet small" disabled={currentPage === 0} onClick={() => onPageChange(currentPage - 1)}><ChevronLeft size={14} /> Previous</button><button className="button quiet small" disabled={currentPage + 1 >= totalPages} onClick={() => onPageChange(currentPage + 1)}>Next <ChevronRight size={14} /></button></div></div>}
      </section>
      <p className="quiet-note"><span>✳</span> Personal expenses stay separate from shared group spending.</p>
    </div>
  );
}

function BudgetsPage({ budgets, month, onAdd, onEdit, onDelete }: { budgets: Budget[]; month: string; onAdd: () => void; onEdit: (budget: Budget) => void; onDelete: (budget: Budget) => void }) {
  const totalLimit = budgets.reduce((sum, budget) => sum + Number(budget.monthlyLimit), 0);
  const totalSpent = budgets.reduce((sum, budget) => sum + Number(budget.currentSpent), 0);
  return (
    <div className="stack-layout">
      <section className="budget-summary-banner">
        <div><span className="eyebrow">A LITTLE ROOM TO PLAN</span><h2>{monthLabel(month)} budget check-in</h2><p>Budgets are gentle guardrails. Make them work for you.</p></div>
        <div className="budget-summary-total"><span>SPENT SO FAR</span><strong>{currency(totalSpent)}</strong><small>of {currency(totalLimit)} planned</small></div>
        <div className="banner-progress"><ProgressBar value={totalLimit ? (totalSpent / totalLimit) * 100 : 0} tone={totalLimit && totalSpent / totalLimit >= 0.9 ? "amber" : "green"} /></div>
      </section>
      {budgets.length > 0 ? <div className="budget-card-grid">
        {budgets.map((budget) => {
          const percentage = Number(budget.percentageUsed);
          const tone = percentage >= 100 ? "red" : percentage >= 80 ? "amber" : "green";
          return <article className="budget-large-card" key={budget.id}>
            <div className="budget-card-head"><span className="budget-category-icon" style={{ background: `${categoryColors[budget.category]}22`, color: categoryColors[budget.category] }}><CategoryMark category={budget.category} /></span><div className="budget-card-actions"><button className="icon-button subtle" aria-label={`Edit ${categoryLabels[budget.category]} budget`} onClick={() => onEdit(budget)}><Pencil size={15} /></button><button className="icon-button subtle danger" aria-label={`Delete ${categoryLabels[budget.category]} budget`} onClick={() => onDelete(budget)}><Trash2 size={15} /></button></div></div>
            <span className="eyebrow">{categoryLabels[budget.category].toUpperCase()}</span>
            <div className="budget-number">{currency(budget.currentSpent)}<small> / {currency(budget.monthlyLimit)}</small></div>
            <ProgressBar value={percentage} tone={tone} />
            <div className="budget-card-footer"><span>{percentage >= 100 ? "You’ve reached this limit" : `${currency(Math.max(budget.monthlyLimit - budget.currentSpent, 0))} left this month`}</span><b className={tone}>{percentage.toFixed(0)}%</b></div>
          </article>;
        })}
        <button className="budget-add-card" onClick={onAdd}><span><Plus size={18} /></span><strong>Add another category</strong><small>Make a little plan for a different part of life</small></button>
      </div> : <section className="panel empty-panel"><EmptyState icon={Target} title="Start with what matters to you" detail="Set a monthly amount for a category. You can always adjust it as life changes." action={<button className="button primary" onClick={onAdd}><Plus size={15} /> Set your first budget</button>} /></section>}
      <div className="soft-note"><Sparkles size={15} /><span><strong>A note on budgets</strong> They’re here to help you notice, not to judge. Adjust any limit whenever you need.</span></div>
    </div>
  );
}

function CreateGroupModal({ busy, onClose, onSave }: { busy: boolean; onClose: () => void; onSave: (name: string) => void }) {
  const [name, setName] = useState("");
  return <Modal title="Create a shared space" onClose={onClose}>
    <form className="form-stack" onSubmit={(event) => { event.preventDefault(); onSave(name.trim()); }}>
      <p className="modal-description">For the people and plans that add up together.</p>
      <label className="field"><span>Give this space a name</span><input autoFocus required minLength={1} maxLength={100} value={name} onChange={(event) => setName(event.target.value)} placeholder="e.g. Flatmates, Goa trip…" /></label>
      <div className="modal-actions"><button type="button" className="button quiet" onClick={onClose}>Cancel</button><button className="button primary" disabled={busy || !name.trim()}><Plus size={15} /> Create space</button></div>
    </form>
  </Modal>;
}

function SharedExpenseModal({ group, busy, onClose, onSave }: { group: GroupDetails; busy: boolean; onClose: () => void; onSave: (payload: { title: string; totalAmount: number; paidBy: string; participantIds: string[]; expenseDate: string }) => void }) {
  const [title, setTitle] = useState("");
  const [amount, setAmount] = useState("");
  const [paidBy, setPaidBy] = useState(group.members[0]?.userId ?? "");
  const [participantIds, setParticipantIds] = useState(group.members.map((member) => member.userId));
  const [expenseDate, setExpenseDate] = useState(today());
  return <Modal title="Add a shared expense" onClose={onClose}>
    <form className="form-stack" onSubmit={(event) => {
      event.preventDefault();
      onSave({ title: title.trim(), totalAmount: Number(amount), paidBy, participantIds, expenseDate });
    }}>
      <label className="field"><span>What did everyone share?</span><input autoFocus required maxLength={200} value={title} onChange={(event) => setTitle(event.target.value)} placeholder="e.g. Dinner, groceries…" /></label>
      <div className="form-row"><label className="field"><span>Total amount <small>INR</small></span><div className="input-prefix"><span>₹</span><input required min="0.01" step="0.01" type="number" value={amount} onChange={(event) => setAmount(event.target.value)} placeholder="0.00" /></div></label><label className="field"><span>Date</span><input required type="date" value={expenseDate} onChange={(event) => setExpenseDate(event.target.value)} /></label></div>
      <label className="field"><span>Paid by</span><select required value={paidBy} onChange={(event) => setPaidBy(event.target.value)}>{group.members.map((member) => <option key={member.userId} value={member.userId}>{member.fullName}</option>)}</select></label>
      <fieldset className="participant-field"><legend>Split equally between</legend>{group.members.map((member) => <label key={member.userId}><input type="checkbox" checked={participantIds.includes(member.userId)} onChange={(event) => setParticipantIds((current) => event.target.checked ? [...current, member.userId] : current.filter((id) => id !== member.userId))} /><span className="avatar tiny">{member.fullName.slice(0, 1).toUpperCase()}</span><span>{member.fullName}</span></label>)}</fieldset>
      <p className="split-hint"><Sparkles size={13} /> We’ll split the amount exactly, down to the last paisa.</p>
      <div className="modal-actions"><button type="button" className="button quiet" onClick={onClose}>Cancel</button><button className="button primary" disabled={busy || participantIds.length === 0}><Plus size={15} /> Add shared expense</button></div>
    </form>
  </Modal>;
}

function GroupsPage({
  groups,
  selectedId,
  details,
  expenses,
  balances,
  userId,
  busy,
  onSelect,
  onCreate,
  onAddMember,
  onAddExpense,
}: {
  groups: Group[];
  selectedId: string;
  details: GroupDetails | null;
  expenses: SharedExpense[];
  balances: GroupBalances | null;
  userId: string;
  busy: boolean;
  onSelect: (id: string) => void;
  onCreate: () => void;
  onAddMember: (id: string, memberId: string) => void;
  onAddExpense: (group: GroupDetails) => void;
}) {
  const [memberId, setMemberId] = useState("");
  const [memberFormOpen, setMemberFormOpen] = useState(false);
  const isCreator = details?.createdBy === userId;
  const sortedExpenses = [...expenses].sort((a, b) => b.expenseDate.localeCompare(a.expenseDate));

  return (
    <div className="group-layout">
      <aside className="group-list panel">
        <div className="group-list-heading"><span className="eyebrow">YOUR SHARED SPACES</span><button className="icon-button subtle" aria-label="Create shared space" onClick={onCreate}><Plus size={17} /></button></div>
        {groups.length > 0 ? groups.map((group, index) => <button key={group.id} className={`group-option ${selectedId === group.id ? "selected" : ""}`} onClick={() => onSelect(group.id)}><span className={`group-avatar group-avatar-${index % 4}`}><Users size={17} /></span><span><strong>{group.name}</strong><small>Started {dateLabel(group.createdAt)}</small></span><ChevronRight size={15} /></button>) : <div className="group-list-empty"><Users size={20} /><p>No shared spaces yet.</p><button className="text-link" onClick={onCreate}>Make one together <ArrowRight size={13} /></button></div>}
        <div className="group-list-note"><span>✳</span> Shared expenses are kept separate from your personal spending.</div>
      </aside>

      {details ? <div className="group-detail">
        <section className="group-hero">
          <div className="group-hero-top"><span className="eyebrow">SHARED SPACE / SINCE {new Date(details.createdAt).getFullYear()}</span><span className="member-count"><Users size={14} /> {details.members.length} members</span></div>
          <div className="group-hero-title"><div><h2>{details.name}</h2><p>Good things are better when the numbers are clear.</p></div><div className="avatar-stack">{details.members.slice(0, 4).map((member, index) => <span className={`avatar avatar-stack-${index}`} key={member.userId}>{member.fullName.slice(0, 1).toUpperCase()}</span>)}</div></div>
          <div className="group-total-row"><span><small>TOTAL SHARED SPENDING</small><strong>{currency(balances?.totalExpenses ?? 0)}</strong></span><button className="button light" onClick={() => onAddExpense(details)}><Plus size={15} /> Add expense</button></div>
        </section>

        <section className="panel group-expenses-panel">
          <div className="panel-heading"><div><span className="eyebrow">THE SHARED TAB</span><h3>Shared expenses</h3></div><span className="soft-count">{expenses.length} total</span></div>
          {sortedExpenses.length > 0 ? <div className="shared-expense-list">{sortedExpenses.map((expense) => {
            const payer = details.members.find((member) => member.userId === expense.paidBy)?.fullName ?? "A member";
            return <div className="shared-expense-row" key={expense.id}><span className="shared-icon"><CreditCard size={17} /></span><span><strong>{expense.title}</strong><small>Paid by {payer} <i>·</i> {dateLabel(expense.expenseDate)}</small></span><span className="shared-total"><strong>{currency(expense.totalAmount)}</strong><small>{expense.splits.length} ways</small></span></div>;
          })}</div> : <EmptyState icon={Receipt} title="The tab is clear" detail="Add a shared expense and we’ll handle the split." action={<button className="button quiet small" onClick={() => onAddExpense(details)}><Plus size={14} /> Add one</button>} />}
        </section>

        <section className="panel balances-panel">
          <div className="panel-heading"><div><span className="eyebrow">EVERYTHING ADDS UP</span><h3>Where everyone stands</h3></div><span className="balance-zero"><Check size={13} /> Zero-sum balanced</span></div>
          {balances?.balances.length ? <div className="balance-list">{balances.balances.map((balance) => <div className="balance-row" key={balance.userId}><span className="avatar small-avatar">{balance.fullName.slice(0, 1).toUpperCase()}</span><span className="balance-name"><strong>{balance.fullName}</strong><small>Paid {currency(balance.totalPaid)} <i>·</i> Share {currency(balance.totalOwed)}</small></span><strong className={`balance-amount ${Number(balance.netBalance) >= 0 ? "positive" : "negative"}`}>{Number(balance.netBalance) >= 0 ? "+" : "−"}{currency(Math.abs(Number(balance.netBalance)))}</strong></div>)}</div> : <EmptyState icon={CircleDollarSign} title="Balances will find their footing" detail="Once you add shared expenses, each person's share will show up here." />}
          {balances?.settlements && balances.settlements.length > 0 && <div className="settlements"><span className="eyebrow">SUGGESTED SETTLEMENTS</span>{balances.settlements.map((settlement, index) => <div className="settlement-row" key={`${settlement.fromUserId}-${settlement.toUserId}-${index}`}><span>{settlement.fromUserName}</span><ArrowRight size={13} /><span>{settlement.toUserName}</span><strong>{currency(settlement.amount)}</strong></div>)}</div>}
        </section>

        <section className="panel member-panel">
          <div className="panel-heading"><div><span className="eyebrow">THE PEOPLE IN THIS</span><h3>Your people</h3></div>{isCreator && <button className="text-link" onClick={() => setMemberFormOpen(!memberFormOpen)}><Plus size={14} /> Add member</button>}</div>
          {memberFormOpen && <form className="add-member-form" onSubmit={(event) => { event.preventDefault(); onAddMember(details.id, memberId.trim()); setMemberId(""); setMemberFormOpen(false); }}><input required pattern="[0-9a-fA-F-]{36}" value={memberId} onChange={(event) => setMemberId(event.target.value)} placeholder="Member’s account UUID" /><button className="button primary small-button" disabled={busy}><Send size={14} /> Invite</button></form>}
          <div className="members-row">{details.members.map((member) => <div className="member-chip" key={member.userId}><span className="avatar tiny">{member.fullName.slice(0, 1).toUpperCase()}</span><span><strong>{member.fullName}</strong><small>{member.userId === details.createdBy ? "Space creator" : "Member"}</small></span></div>)}</div>
        </section>
      </div> : <section className="panel empty-panel group-empty"><EmptyState icon={Users} title={groups.length ? "Choose a shared space" : "Good plans start together"} detail={groups.length ? "Select a space on the left to see the shared tab." : "Create a space for a trip, a home, or anything you share."} action={!groups.length ? <button className="button primary" onClick={onCreate}><Plus size={15} /> Create a shared space</button> : undefined} /></section>}
    </div>
  );
}

function AnalyticsPage({ month, summary, categories: breakdown, monthly, insights, busy, onGenerate }: { month: string; summary: Summary | null; categories: CategoryBreakdown[]; monthly: MonthlyTrend[]; insights: Insight[]; busy: boolean; onGenerate: () => void }) {
  const maxTrend = Math.max(...monthly.map((item) => item.totalAmount), 1);
  return (
    <div className="stack-layout">
      <section className="analytics-top">
        <div className="analytics-total"><span className="eyebrow">TOTAL SPENDING / {monthLabel(month).toUpperCase()}</span><strong>{currency(summary?.totalExpenses ?? 0)}</strong><small>{summary?.transactionCount ?? 0} transactions <i>·</i> Average {currency(summary?.averageDailySpending ?? 0)} / day</small></div>
        <div className="analytics-comparison">{summary?.previousMonthComparison ? <><span className="eyebrow">COMPARED TO {monthLabel(summary.previousMonthComparison.previousMonth).toUpperCase()}</span><strong className={summary.previousMonthComparison.spendingDirection === "DECREASED" ? "positive" : ""}>{summary.previousMonthComparison.spendingDirection === "DECREASED" ? "−" : summary.previousMonthComparison.spendingDirection === "INCREASED" ? "+" : ""}{Math.abs(Number(summary.previousMonthComparison.percentageChange)).toFixed(1)}%</strong><small>{summary.previousMonthComparison.spendingDirection.toLowerCase()} <i>·</i> {currency(Math.abs(Number(summary.previousMonthComparison.difference)))}</small></> : <><span className="eyebrow">MONTH-ON-MONTH</span><strong>—</strong><small>More history makes this comparison useful</small></>}</div>
      </section>
      <div className="analytics-grid">
        <section className="panel analytics-trend-panel"><div className="panel-heading"><div><span className="eyebrow">THE LONGER VIEW</span><h3>Month by month</h3></div><span className="soft-count">Last {monthly.length} months</span></div>
          {monthly.length > 0 ? <div className="analytics-chart">{monthly.map((item, index) => <div className="analytics-bar-column" key={item.month}><span>{currency(item.totalAmount)}</span><div><i className={index === monthly.length - 1 ? "current" : ""} style={{ height: `${Math.max(item.totalAmount / maxTrend * 100, 3)}%` }} /></div><small>{monthLabel(item.month)}</small></div>)}</div> : <EmptyState icon={BarChart3} title="A pattern takes a little time" detail="Your monthly spending will appear here." />}
        </section>
        <section className="panel analytics-category-panel"><div className="panel-heading"><div><span className="eyebrow">THE DETAILS</span><h3>Category breakdown</h3></div></div>
          {breakdown.length > 0 ? <div className="analytics-category-list">{breakdown.map((item) => <div key={item.category}><div className="analytics-category-top"><span><CategoryMark category={item.category} />{categoryLabels[item.category]}</span><b>{currency(item.totalAmount)}</b></div><ProgressBar value={item.percentage} /><small>{item.percentage.toFixed(1)}% of spending <i>·</i> {item.transactionCount} transactions</small></div>)}</div> : <EmptyState icon= {CircleDollarSign} title="A little data goes a long way" detail="Category insights appear as you track expenses." />}
        </section>
      </div>
      <section className="insight-feature">
        <div className="insight-feature-copy"><span className="eyebrow"><Sparkles size={13} /> A THOUGHTFUL LOOK AT YOUR SPENDING</span><h2>Make room for <em>the useful patterns.</em></h2><p>Get a personalized monthly reflection based on your spending summary. Your raw expense details are not sent to the AI provider.</p><button className="button dark" disabled={busy || !summary?.transactionCount} onClick={onGenerate}><Sparkles size={15} /> {busy ? "Finding a pattern…" : "Generate this month’s insight"}</button>{!summary?.transactionCount && <small className="disabled-hint">Add an expense this month to get an insight.</small>}</div>
        <div className="insight-feature-art"><span>✳</span><i /><b /></div>
      </section>
      <section className="panel history-panel"><div className="panel-heading"><div><span className="eyebrow">SAVED REFLECTIONS</span><h3>Your insight history</h3></div><span className="soft-count">{insights.length} saved</span></div>
        {insights.length > 0 ? <div className="insight-history-list">{insights.map((insight) => <article key={insight.id} className="history-item"><div className="history-date"><Sparkles size={15} /><span>{monthLabel(insight.month)}</span></div><div className="history-copy"><p>{insight.insightText}</p>{insight.recommendations.length > 0 && <ul>{insight.recommendations.slice(0, 3).map((tip, index) => <li key={`${insight.id}-${index}`}>{tip}</li>)}</ul>}<small>Generated {dateLabel(insight.generatedAt)} <i>·</i> {insight.model}</small></div></article>)}</div> : <EmptyState icon={Sparkles} title="No reflections saved yet" detail="Your first monthly insight will live here, ready whenever you need it." />}
      </section>
    </div>
  );
}

function AlertsPage({ alerts, onMarkRead }: { alerts: Alert[]; onMarkRead: (id: string) => void }) {
  const unread = alerts.filter((alert) => !alert.isRead).length;
  return <div className="stack-layout">
    <section className="alert-summary"><span className="alert-summary-icon"><Bell size={20} /></span><div><span className="eyebrow">YOUR BUDGET UPDATES</span><strong>{unread ? `${unread} little ${unread === 1 ? "nudge" : "nudges"} to check in on` : "All clear for now."}</strong><small>These notes help you notice when a budget reaches a milestone.</small></div><span className="alert-summary-number">{String(unread).padStart(2, "0")}</span></section>
    <section className="panel alerts-panel"><div className="panel-heading"><div><span className="eyebrow">RECENT ACTIVITY</span><h3>Budget notifications</h3></div><span className="soft-count">{alerts.length} total</span></div>
      {alerts.length > 0 ? <div className="alerts-list">{alerts.map((alert) => <article className={`alert-item ${alert.isRead ? "read" : "unread"}`} key={alert.id}><span className={`alert-type-icon ${alert.alertType.toLowerCase()}`}><Bell size={16} /></span><div className="alert-copy"><strong>{alert.message}</strong><small>{dateLabel(alert.triggeredAt)} <i>·</i> {alert.alertType.replace("THRESHOLD_", "")}% milestone</small></div>{!alert.isRead && <button className="button quiet small" onClick={() => onMarkRead(alert.id)}><Check size={14} /> Mark read</button>}</article>)}</div> : <EmptyState icon={Bell} title="Nothing needs your attention" detail="Budget milestones will appear here if anything changes." />}
    </section>
  </div>;
}

function ProfilePage({ profile, busy, onSave, onLogout }: { profile: UserProfile; busy: boolean; onSave: (name: string) => void; onLogout: () => void }) {
  const [name, setName] = useState(profile.fullName);
  useEffect(() => setName(profile.fullName), [profile.fullName]);
  return <div className="profile-layout">
    <section className="profile-cover"><span className="profile-cover-star">✳</span><span className="avatar profile-large-avatar">{profile.fullName.slice(0, 1).toUpperCase()}</span><div><span className="eyebrow">YOUR PAISA SPACE</span><h2>{profile.fullName}</h2><p>{profile.email}</p></div></section>
    <section className="panel profile-form-panel"><div className="panel-heading"><div><span className="eyebrow">THE DETAILS</span><h3>Account information</h3></div></div>
      <form className="profile-form" onSubmit={(event) => { event.preventDefault(); onSave(name.trim()); }}><label className="field"><span>Display name</span><input required minLength={2} maxLength={100} value={name} onChange={(event) => setName(event.target.value)} /></label><label className="field"><span>Email address</span><input disabled value={profile.email} /><small>Email changes aren’t available right now.</small></label><div className="profile-actions"><button className="button primary" disabled={busy || name.trim() === profile.fullName}><Check size={15} /> Save changes</button><button type="button" className="button quiet logout-action" onClick={onLogout}><LogOut size={15} /> Sign out</button></div></form>
    </section>
    <div className="soft-note"><CreditCard size={15} /><span><strong>Your privacy, your pace</strong> This tracker doesn’t connect to a bank account. Your entries stay within your account.</span></div>
  </div>;
}

export default App;
