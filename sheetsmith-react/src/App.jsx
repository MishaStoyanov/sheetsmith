import { useEffect, useState } from 'react';
import { themes } from './theme.js';
import AppShell from './AppShell.jsx';
import AnalyticsScreen from './AnalyticsScreen.jsx';
import PricesScreen from './PricesScreen.jsx';
import { ChartIcon, ChatIcon, ClockIcon, CompareIcon, SheetIcon, TagIcon, UsersIcon } from './components/NavIcons.jsx';
import ImproveScreen from './ImproveScreen.jsx';
import UsersScreen from './UsersScreen.jsx';
import CompareScreen from './CompareScreen.jsx';
import HistoryScreen from './HistoryScreen.jsx';
import { forgetDocuments } from './openDocument.js';
import LoginScreen from './LoginScreen.jsx';
import NotFound from './NotFound.jsx';
import SettingsPanel from './SettingsPanel.jsx';
import { useHashRoute } from './useHashRoute.js';
import { getCapabilities } from './settingsApi.js';
import { configureAuth, getCurrentUser, logout, restoreSession } from './authApi.js';
import { askForMoreBudget, getMySpend, markBudgetDecisionSeen } from './settingsApi.js';

/**
 * The root: what this instance is, who is looking at it, and which screen that means. Everything
 * about a spreadsheet lives in ImproveScreen — the two were one component until there was more than
 * one screen to show.
 */
export default function App() {
  const [theme, setTheme] = useState(() => localStorage.getItem('ss-theme') ?? 'dark');
  const setThemeAndSave = (t) => { setTheme(t); localStorage.setItem('ss-theme', t); };

  const [settingsOpen, setSettingsOpen] = useState(false);
  // Bumped when the settings close, so the open document re-reads what they decide.
  const [settingsVersion, setSettingsVersion] = useState(0);
  const [providerMode, setProviderMode] = useState(null);
  const [route, go] = useHashRoute('improve');
  const [spend, setSpend] = useState(null);

  // An older build has no /api/capabilities; treating that as "chat on" keeps it working, and a
  // server that really has the chat off answers the question rather than staying silent.
  // authEnabled defaults false for the same reason read the other way round: a build that does not
  // report it has no authentication either, so the honest fallback is "nobody is asked to log in".
  const [capabilities, setCapabilities] = useState({ chatEnabled: true, suggestionsEnabled: true, sendsOnlyStructure: false, authEnabled: false });

  // Who is signed in, and whether that question has been answered yet. The third state matters:
  // rendering the login screen while the cookie is still being exchanged would flash it in front
  // of someone who is signed in perfectly well.
  const [user, setUser] = useState(() => getCurrentUser());
  const [authChecked, setAuthChecked] = useState(false);

  useEffect(() => {
    getCapabilities()
      .then(async (caps) => {
        setCapabilities(caps);
        setProviderMode(caps.cloudModel ? 'CLOUD' : 'LOCAL');
        // Told once, so every API module can stay unaware of the difference.
        configureAuth(caps.authEnabled);
        if (caps.authEnabled) {
          // The access token never survives a reload — only the httpOnly cookie does, so the
          // session is restored by spending it rather than by reading anything back.
          const restored = await restoreSession();
          setUser(restored?.user ?? null);
        }
      })
      .catch(() => {})
      .finally(() => setAuthChecked(true));
  }, []);

  // Re-read whenever the screen changes, which is the cheapest honest approximation of "after
  // something was spent": every flow that costs money ends with the person going somewhere. It
  // asks for nothing when there is nobody to ask about, and a failure leaves the indicator absent
  // rather than wrong — a stale ceiling is worse than none.
  useEffect(() => {
    if (!capabilities.authEnabled || !user) return undefined;
    let live = true;
    getMySpend()
      .then(result => { if (live) setSpend(result); })
      .catch(() => { if (live) setSpend(null); });
    return () => { live = false; };
  }, [capabilities.authEnabled, user, route]);

  // Both of these re-read afterwards rather than guessing at the new state: what the button did is
  // the server's answer, not this component's assumption about it.
  const refreshSpend = () => getMySpend().then(setSpend).catch(() => {});

  const handleAskForBudget = async () => {
    try {
      await askForMoreBudget();
    } finally {
      await refreshSpend();
    }
  };

  const handleDismissBudgetDecision = async () => {
    try {
      await markBudgetDecisionSeen();
    } finally {
      await refreshSpend();
    }
  };

  const handleCloseSettings = () => {
    setSettingsOpen(false);
    setSettingsVersion(v => v + 1);
    getCapabilities().then(caps => setProviderMode(caps.cloudModel ? 'CLOUD' : 'LOCAL')).catch(() => {});
  };

  const handleSignOut = async () => {
    await logout();
    forgetDocuments();
    setUser(null);
    go('improve');
  };

  // Nothing is rendered until it is known whether a login is needed, so the app never flashes a
  // screen the user does not need — nor asks for the open document before it may.
  if (!authChecked) {
    return <div style={{ ...themes[theme], minHeight: '100vh', background: 'var(--canvas)' }} />;
  }

  if (capabilities.authEnabled && !user) {
    return <LoginScreen theme={theme} onSignedIn={setUser} />;
  }

  // Built from what the instance has rather than hidden with CSS: an entry that leads somewhere
  // refusing to answer is worse than no entry at all.
  // What this person may do to other accounts. Absent means no accounts exist, which is its own
  // answer: with authentication off there is nobody to manage.
  const manages = user?.role === 'ADMIN' || user?.role === 'SUPERADMIN';

  // Removing anything is the superadmin's alone — with no accounts at all, the person at the
  // keyboard is the operator and there is nobody to withhold it from. Passed down rather than
  // read again in each screen, so there is one place the rule can be wrong.
  // The superadmin, or — with no accounts at all — the person at the keyboard, who is the operator
  // by definition. It answers three questions that turned out to be the same one: who may remove
  // work, who may point the instance at a provider with a key, and who may say what a token costs.
  const mayDelete = !capabilities.authEnabled || user?.role === 'SUPERADMIN';
  const mayConfigure = mayDelete;
  // How much data the AI gets is an administrator's to set too, so they see that part alone.
  const maySetAccess = mayConfigure || manages;
  const hasKeys = Boolean(capabilities.authEnabled && user);

  const tabs = [
    { route: 'improve', label: 'Improve', icon: <SheetIcon /> },
    ...(capabilities.chatEnabled ? [{ route: 'chat', label: 'Chat', icon: <ChatIcon /> }] : []),
    { route: 'compare', label: 'Compare', icon: <CompareIcon /> },
    { route: 'history', label: 'History', icon: <ClockIcon /> },
    { route: 'analytics', label: 'Analytics', icon: <ChartIcon /> },
    // Beside analytics rather than inside settings: settings are about which model this instance
    // talks to now, prices are a reference table that outlives the choice.
    { route: 'prices', label: 'Prices', icon: <TagIcon /> },
    // Only where there are accounts to manage, and only for somebody who may manage them. Hidden
    // is all it is, though: the refusal lives in the method guard on the server and holds for a
    // request that never opened this menu.
    ...(capabilities.authEnabled && manages ? [{ route: 'users', label: 'Users', icon: <UsersIcon /> }] : []),
  ];

  const documentScreen = view => (
    <ImproveScreen key="document" view={view} onNavigate={go} theme={theme} settingsVersion={settingsVersion} capabilities={capabilities} providerMode={providerMode}
      onOpenSettings={mayConfigure ? () => setSettingsOpen(true) : null} />
  );

  const screens = {
    improve: documentScreen('improve'),
    ...(capabilities.chatEnabled ? { chat: documentScreen('chat') } : {}),
    compare: <CompareScreen />,
    history: <HistoryScreen authEnabled={capabilities.authEnabled} mayDelete={mayDelete} />,
    analytics: <AnalyticsScreen theme={theme} user={user} />,
    prices: <PricesScreen mayDelete={mayDelete} mayEdit={mayConfigure} />,
    ...(capabilities.authEnabled && manages
      ? { users: <UsersScreen currentUser={user} onSelfRenamed={name => setUser(u => ({ ...u, name }))} /> }
      : {}),
  };

  return (
    // The font and the text colour belong on the themed root, not only inside AppShell:
    // the settings panel is a sibling of the shell, and without them here it fell back to
    // the browser's default face and black text on the dark theme.
    <div style={{ ...themes[theme], height: '100vh', boxSizing: 'border-box', fontFamily: "'Instrument Sans', system-ui, sans-serif", color: 'var(--text)' }}>
      <AppShell
        spend={user ? spend : null}
        onAskForBudget={handleAskForBudget}
        onDismissBudgetDecision={handleDismissBudgetDecision}
        theme={theme}
        onToggleTheme={() => setThemeAndSave(theme === 'light' ? 'dark' : 'light')}
        providerMode={providerMode}
        user={user}
        route={route}
        onNavigate={go}
        mayConfigure={mayConfigure}
        onOpenSettings={maySetAccess || hasKeys ? () => setSettingsOpen(true) : null}
        onSignOut={handleSignOut}
        tabs={tabs}
      >
        {screens[route] ?? <NotFound onHome={() => go('improve')} />}
      </AppShell>

      {/* The whole panel is the superadmin's now, storage tab included: it holds the provider keys
          and the folder the files live in. The screen only stops offering it — the refusal is the
          chain and the service guards, and it holds for a request that never opened this panel. */}
      <SettingsPanel open={settingsOpen} onClose={handleCloseSettings} maySetStorage={mayConfigure} accessOnly={!mayConfigure && manages} keys={hasKeys} keysOnly={!maySetAccess} />
    </div>
  );
}
