import type {
  Alert,
  Budget,
  Category,
  CategoryBreakdown,
  Expense,
  Group,
  GroupBalances,
  GroupDetails,
  Insight,
  MonthlyTrend,
  PageResult,
  Summary,
  SharedExpense,
  UserProfile,
} from "./types";

const TOKEN_KEY = "paisa.session-token";

export class ApiError extends Error {
  constructor(
    message: string,
    public readonly status: number,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

export const getStoredToken = () => sessionStorage.getItem(TOKEN_KEY);

export function storeToken(token: string | null) {
  if (token) sessionStorage.setItem(TOKEN_KEY, token);
  else sessionStorage.removeItem(TOKEN_KEY);
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  const token = getStoredToken();

  if (init.body && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }
  if (token) headers.set("Authorization", `Bearer ${token}`);

  let response: Response;
  try {
    response = await fetch(path, { ...init, headers });
  } catch {
    throw new ApiError("Can't reach the API. Check that the services are running and try again.", 0);
  }

  if (!response.ok) {
    const body = (await response.json().catch(() => null)) as
      | { message?: string; error?: string; details?: string[] }
      | null;
    const message = body?.message || body?.details?.join(", ") || body?.error || `Request failed (${response.status})`;
    if (response.status === 401) storeToken(null);
    throw new ApiError(message, response.status);
  }

  if (response.status === 204) return undefined as T;
  return (await response.json()) as T;
}

const json = (method: string, body?: unknown): RequestInit => ({
  method,
  ...(body === undefined ? {} : { body: JSON.stringify(body) }),
});

export const api = {
  async login(email: string, password: string) {
    return request<{ token: string; tokenType: string; expiresIn: number }>("/api/auth/login", json("POST", { email, password }));
  },
  register(fullName: string, email: string, password: string) {
    return request<UserProfile>("/api/auth/register", json("POST", { fullName, email, password }));
  },
  profile() {
    return request<UserProfile>("/api/users/me");
  },
  updateProfile(fullName: string) {
    return request<UserProfile>("/api/users/me", json("PUT", { fullName }));
  },
  expenses(page = 0) {
    return request<PageResult<Expense>>(`/api/expenses?page=${page}&size=100`);
  },
  createExpense(payload: {
    title: string;
    amount: number;
    category: Category;
    description?: string;
    expenseDate: string;
  }) {
    return request<Expense>("/api/expenses", json("POST", payload));
  },
  updateExpense(id: string, payload: {
    title: string;
    amount: number;
    category: Category;
    description?: string;
    expenseDate: string;
  }) {
    return request<Expense>(`/api/expenses/${id}`, json("PUT", payload));
  },
  deleteExpense(id: string) {
    return request<void>(`/api/expenses/${id}`, json("DELETE"));
  },
  summary(month: string) {
    return request<Summary>(`/api/analytics/summary?month=${encodeURIComponent(month)}`);
  },
  categories(month: string) {
    return request<CategoryBreakdown[]>(`/api/analytics/categories?month=${encodeURIComponent(month)}`);
  },
  monthly(months = 6) {
    return request<MonthlyTrend[]>(`/api/analytics/monthly?months=${months}`);
  },
  generateInsight(month: string) {
    return request<Insight>("/api/analytics/insights", json("POST", { month }));
  },
  insights(month?: string) {
    const query = new URLSearchParams({ page: "0", size: "20" });
    if (month) query.set("month", month);
    return request<{ content: Insight[]; totalElements: number; totalPages: number; currentPage: number }>(
      `/api/analytics/insights?${query.toString()}`,
    );
  },
  budgets(month: string) {
    return request<Budget[]>(`/api/budgets?month=${encodeURIComponent(month)}`);
  },
  createBudget(payload: { category: Category; monthlyLimit: number; month: string }) {
    return request<Budget>("/api/budgets", json("POST", payload));
  },
  updateBudget(id: string, monthlyLimit: number) {
    return request<Budget>(`/api/budgets/${id}`, json("PUT", { monthlyLimit }));
  },
  deleteBudget(id: string) {
    return request<void>(`/api/budgets/${id}`, json("DELETE"));
  },
  alerts() {
    return request<Alert[]>("/api/alerts?unreadOnly=false");
  },
  markAlertRead(id: string) {
    return request<Alert>(`/api/alerts/${id}/read`, json("PATCH"));
  },
  groups() {
    return request<Group[]>("/api/groups");
  },
  group(id: string) {
    return request<GroupDetails>(`/api/groups/${id}`);
  },
  createGroup(name: string) {
    return request<Group>("/api/groups", json("POST", { name }));
  },
  addGroupMember(groupId: string, userId: string) {
    return request<GroupDetails>(`/api/groups/${groupId}/members`, json("POST", { userId }));
  },
  groupExpenses(id: string) {
    return request<SharedExpense[]>(`/api/groups/${id}/expenses`);
  },
  createSharedExpense(groupId: string, payload: {
    title: string;
    totalAmount: number;
    paidBy: string;
    participantIds: string[];
    expenseDate: string;
  }) {
    return request<SharedExpense>(`/api/groups/${groupId}/expenses`, json("POST", payload));
  },
  groupBalances(id: string) {
    return request<GroupBalances>(`/api/groups/${id}/balances`);
  },
};
