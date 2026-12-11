import { create } from 'zustand';
import type { Session } from './types';

interface SessionState {
  session: Session | null;
  generation: number;
  setSession: (session: Session | null) => void;
}
export const useSession = create<SessionState>((set) => ({
  session: null,
  generation: 0,
  setSession: (session) =>
    set((state) => ({ session, generation: state.generation + 1 })),
}));
