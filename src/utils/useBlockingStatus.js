import {useEffect, useState} from 'react';
import {AppState} from 'react-native';
import {getPermissionStatus, isBlockingEnabled, startBlockerService} from './nativeApi';
import {reportTo} from './report';

export const BLOCKING_STATUS = {
  checking: 'Checking blocking…',
  missing: 'Blocking permissions missing',
  paused: 'Blocking paused',
  active: 'Blocking active',
  failed: 'Blocking couldn’t start',
  unknown: 'Blocking status unavailable',
};

export default function useBlockingStatus(focusUntil = 0) {
  const [status, setStatus] = useState({permissions: {}, state: 'checking'});

  useEffect(() => {
    let request = 0;
    let disposed = false;
    async function refresh() {
      const id = ++request;
      const current = () => !disposed && id === request;
      let permissions;
      try {
        permissions = await getPermissionStatus();
        if (!current()) return;
        if (!permissions.usageStats || !permissions.overlay) {
          setStatus({permissions, state: 'missing'});
          return;
        }

        const enabled = permissions.focusRunning || focusUntil > Date.now() || await isBlockingEnabled();
        if (!current()) return;
        // Coming back to the launcher checks again: keep saying "active" until
        // the answer is in, or the line on home blinks off and on.
        setStatus(old => ({
          permissions,
          state: !enabled ? 'paused' : old.state === 'active' ? 'active' : 'checking',
        }));
        try {
          await startBlockerService();
          if (current() && enabled) setStatus({permissions, state: 'active'});
        } catch (error) {
          if (current() && enabled) setStatus({permissions, state: 'failed'});
          reportTo('blocking.start')(error);
        }
      } catch (error) {
        if (current()) setStatus({permissions: permissions || {}, state: 'unknown'});
        reportTo('blocking.status')(error);
      }
    }

    refresh();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') refresh();
    });
    return () => {
      disposed = true;
      sub.remove();
    };
  }, [focusUntil]);

  return status;
}
