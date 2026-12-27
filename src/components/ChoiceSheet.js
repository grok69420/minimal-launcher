import React from 'react';
import BottomSheet, {SheetRow} from './BottomSheet';
import Icon from './Icon';

// Pick one value from a short list.
export default function ChoiceSheet({visible, title, subtitle, options, value, onPick, onClose}) {
  return (
    <BottomSheet visible={visible} onClose={onClose} title={title} subtitle={subtitle}>
      {options.map(o => (
        <SheetRow
          key={String(o.value)}
          label={o.label}
          onPress={() => onPick(o.value)}
          accessibilityState={{selected: o.value === value}}
          right={o.value === value ? <Icon name="check" /> : null}
        />
      ))}
    </BottomSheet>
  );
}
