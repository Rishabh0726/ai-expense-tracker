export const categories = [
  "FOOD",
  "TRANSPORT",
  "SHOPPING",
  "BILLS",
  "ENTERTAINMENT",
  "HEALTH",
  "EDUCATION",
  "TRAVEL",
  "OTHER",
] as const;

export type Category = (typeof categories)[number];
export type Page = "overview" | "expenses" | "budgets" | "groups" | "analytics" | "alerts" | "profile";

export interface UserProfile {
  id: string;
  fullName: string;
  email: string;
}

export interface Expense {
  id: string;
  userId: string;
  title: string;
  amount: number;
  category: Category;
  description?: string | null;
  expenseDate: string;
  createdAt: string;
  updatedAt: string;
}

export interface PageResult<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  currentPage: number;
}

export interface Summary {
  month: string;
  currency: string;
  totalExpenses: number;
  transactionCount: number;
  averageDailySpending: number;
  topCategory: Category | null;
  topCategoryAmount: number;
  previousMonthComparison?: {
    previousMonth: string;
    previousMonthTotal: number;
    difference: number;
    percentageChange: number;
    spendingDirection: "INCREASED" | "DECREASED" | "UNCHANGED";
  } | null;
}

export interface CategoryBreakdown {
  category: Category;
  totalAmount: number;
  transactionCount: number;
  percentage: number;
}

export interface MonthlyTrend {
  month: string;
  totalAmount: number;
  transactionCount: number;
}

export interface Budget {
  id: string;
  category: Category;
  monthlyLimit: number;
  month: string;
  currentSpent: number;
  percentageUsed: number;
}

export interface Alert {
  id: string;
  budgetId: string;
  message: string;
  alertType: string;
  triggeredAt: string;
  isRead: boolean;
}

export interface Group {
  id: string;
  name: string;
  createdBy: string;
  createdAt: string;
}

export interface GroupMember {
  userId: string;
  fullName: string;
  joinedAt: string;
}

export interface GroupDetails extends Group {
  members: GroupMember[];
}

export interface ExpenseSplit {
  id: string;
  userId: string;
  amountOwed: number;
}

export interface SharedExpense {
  id: string;
  groupId: string;
  paidBy: string;
  title: string;
  totalAmount: number;
  splitType: string;
  expenseDate: string;
  createdAt: string;
  splits: ExpenseSplit[];
}

export interface MemberBalance {
  userId: string;
  fullName: string;
  totalPaid: number;
  totalOwed: number;
  netBalance: number;
}

export interface Settlement {
  fromUserId: string;
  fromUserName: string;
  toUserId: string;
  toUserName: string;
  amount: number;
}

export interface GroupBalances {
  groupId: string;
  totalExpenses: number;
  balances: MemberBalance[];
  settlements: Settlement[];
}

export interface Insight {
  id: string;
  month: string;
  insightText: string;
  recommendations: string[];
  model: string;
  generatedAt: string;
}

export interface ApiErrorShape {
  message?: string;
  details?: string[];
  error?: string;
}
