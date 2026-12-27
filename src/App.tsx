import React, { useEffect, useState } from 'react';
import { AppProvider, useApp } from './store/AppContext';
import { CreateFamilyScreen, JoinFamilyScreen, PairingScreen } from './screens/OnboardingScreens';
import { AppLockOverlay, ParentLockScreen } from './screens/LockScreens';
import { ParentHomeScreen, ParentRoute } from './screens/ParentHomeScreen';
import { PackageScreen } from './screens/PackageScreen';
import {
  AppDetailScreen,
  ChildDetailScreen,
  DeviceAppsScreen,
  DeviceSectionScreen,
  DeviceStatsScreen,
  FeatureControlScreen,
} from './screens/DeviceDetailScreen';
import { ReportsHubScreen } from './screens/ReportsHubScreen';
import { ControlCodeScreen, SettingsScreen, UpdateScreen } from './screens/SettingsScreens';
import {
  ChildAppDetailScreen,
  ChildAppsScreen,
  ChildHomeScreen,
  ChildPermissionsScreen,
  ChildRoute,
  ChildSettingsScreen,
  UsagePanelScreen,
} from './screens/ChildScreens';
import { SelfTestScreen } from './screens/SelfTestScreen';

type ParentHomeTab = 'family' | 'health' | 'home' | 'alerts' | 'settings';

const AppRouter: React.FC = () => {
  const { state, parentUnlocked, unlockParent, setPreviewChild } = useApp();
  const [onboardingStep, setOnboardingStep] = useState<'join' | 'create'>('join');
  const [parentTab, setParentTab] = useState<ParentHomeTab>('home');
  const [parentStack, setParentStack] = useState<ParentRoute[]>([{ name: 'home' }]);
  const [childStack, setChildStack] = useState<ChildRoute[]>([{ name: 'home' }]);

  const parentRoute = parentStack[parentStack.length - 1] ?? { name: 'home' as const };
  const childRoute = childStack[childStack.length - 1] ?? { name: 'home' as const };

  useEffect(() => {
    window.scrollTo({ top: 0, behavior: 'instant' as ScrollBehavior });
  }, [parentRoute.name, childRoute.name, parentTab, state.previewChild, state.session.role]);

  const pushParent = (route: ParentRoute) => {
    if (route.name === 'home') {
      setParentStack([{ name: 'home' }]);
      return;
    }
    setParentStack((prev) => [...prev, route]);
  };

  const popParent = () => {
    setParentStack((prev) => (prev.length > 1 ? prev.slice(0, -1) : [{ name: 'home' }]));
  };

  const pushChild = (route: ChildRoute) => {
    if (route.name === 'home') {
      setChildStack([{ name: 'home' }]);
      return;
    }
    setChildStack((prev) => [...prev, route]);
  };

  const popChild = () => {
    setChildStack((prev) => (prev.length > 1 ? prev.slice(0, -1) : [{ name: 'home' }]));
  };

  // Unpaired gate
  if (!state.session.role) {
    if (onboardingStep === 'create') {
      return (
        <CreateFamilyScreen
          onBack={() => setOnboardingStep('join')}
          onCreated={() => {
            setParentStack([{ name: 'home' }]);
            setParentTab('home');
          }}
        />
      );
    }
    return (
      <JoinFamilyScreen
        onCreateFamily={() => setOnboardingStep('create')}
        onJoined={() => {
          setChildStack([{ name: 'home' }]);
        }}
      />
    );
  }

  // Optional parent control code lock
  if (state.session.role === 'parent' && state.session.hasPin && !parentUnlocked && !state.previewChild) {
    return (
      <>
        <ParentLockScreen onUnlocked={unlockParent} />
        <AppLockOverlay />
      </>
    );
  }

  // Child mode or parent previewing child
  if (state.previewChild || state.session.role === 'child') {
    const isPreview = state.previewChild && state.session.role === 'parent';
    const exitPreview = () => {
      setPreviewChild(false);
      setChildStack([{ name: 'home' }]);
    };

    let screen: React.ReactNode;
    switch (childRoute.name) {
      case 'apps':
        screen = <ChildAppsScreen onBack={popChild} onNavigate={pushChild} />;
        break;
      case 'appDetail':
        screen = <ChildAppDetailScreen packageName={childRoute.packageName} onBack={popChild} />;
        break;
      case 'usage':
        screen = <UsagePanelScreen onBack={popChild} />;
        break;
      case 'permissions':
        screen = <ChildPermissionsScreen onBack={popChild} />;
        break;
      case 'settings':
        screen = <ChildSettingsScreen onBack={popChild} onNavigate={pushChild} />;
        break;
      case 'selfTest':
        screen = <SelfTestScreen onBack={popChild} />;
        break;
      case 'home':
      default:
        screen = (
          <ChildHomeScreen
            isPreview={isPreview}
            onExitPreview={exitPreview}
            onNavigate={pushChild}
          />
        );
        break;
    }

    return (
      <>
        {screen}
        <AppLockOverlay />
      </>
    );
  }

  // Parent dashboard & sub-screens
  let screen: React.ReactNode;
  switch (parentRoute.name) {
    case 'pairing':
      screen = <PairingScreen onDone={popParent} />;
      break;
    case 'package':
      screen = <PackageScreen onBack={popParent} />;
      break;
    case 'device':
      screen = (
        <ChildDetailScreen
          deviceId={parentRoute.deviceId}
          onBack={popParent}
          onNavigate={pushParent}
        />
      );
      break;
    case 'deviceStats':
      screen = <DeviceStatsScreen deviceId={parentRoute.deviceId} onBack={popParent} />;
      break;
    case 'deviceApps':
      screen = (
        <DeviceAppsScreen
          deviceId={parentRoute.deviceId}
          onBack={popParent}
          onOpenApp={(packageName) =>
            pushParent({ name: 'appDetail', deviceId: parentRoute.deviceId, packageName })
          }
        />
      );
      break;
    case 'deviceSection':
      screen = (
        <DeviceSectionScreen
          deviceId={parentRoute.deviceId}
          section={parentRoute.section}
          onBack={popParent}
        />
      );
      break;
    case 'appDetail':
      screen = (
        <AppDetailScreen
          deviceId={parentRoute.deviceId}
          packageName={parentRoute.packageName}
          onBack={popParent}
        />
      );
      break;
    case 'features':
      screen = <FeatureControlScreen deviceId={parentRoute.deviceId} onBack={popParent} />;
      break;
    case 'reports':
      screen = <ReportsHubScreen initialTab={parentRoute.tab} onBack={popParent} />;
      break;
    case 'settings':
      screen = <SettingsScreen onBack={popParent} onNavigate={pushParent} />;
      break;
    case 'controlCode':
      screen = <ControlCodeScreen onBack={popParent} />;
      break;
    case 'selfTest':
      screen = <SelfTestScreen onBack={popParent} />;
      break;
    case 'update':
      screen = <UpdateScreen onBack={popParent} />;
      break;
    case 'home':
    default:
      screen = (
        <ParentHomeScreen
          tab={parentTab}
          onTabChange={setParentTab}
          onNavigate={pushParent}
        />
      );
      break;
  }

  return (
    <>
      {screen}
      <AppLockOverlay />
    </>
  );
};

export function App(): React.ReactElement {
  return (
    <AppProvider>
      <AppRouter />
    </AppProvider>
  );
}

export default App;
