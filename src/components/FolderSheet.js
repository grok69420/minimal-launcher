import React, {useState, useEffect, useRef} from 'react';
import {View, Text, TextInput, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet, {SheetRow, Toggle} from './BottomSheet';
import {useSheetStyles} from '../utils/sheetTheme';

// Folder actions: rename, block every app in it, delete.
export default function FolderSheet({folder: current, onRename, onToggleBlock, onDelete, onClose}) {
  const styles = useSheetStyles(makeStyles);
  // Stays mounted while the sheet slides away.
  const last = useRef(null);
  if (current) last.current = current;
  const folder = last.current;
  const [name, setName] = useState('');
  const [renaming, setRenaming] = useState(false);
  const id = current ? current.id : null;
  useEffect(() => setRenaming(false), [id]);
  if (!folder) return null;
  const save = () => {
    onRename(name.trim() || folder.name);
    setRenaming(false);
  };
  return (
    <BottomSheet
      tall={renaming}
      visible={!!current}
      onClose={onClose}
      title={folder.name}
      subtitle={`${folder.apps.length} ${folder.apps.length === 1 ? 'app' : 'apps'}`}>
      {renaming ? (
        <View style={styles.renameRow}>
          <TextInput
            style={styles.input}
            value={name}
            onChangeText={setName}
            autoFocus
            accessibilityLabel="Folder name"
            returnKeyType="done"
            onSubmitEditing={save}
          />
          <PressScale onPress={save} accessibilityRole="button" style={styles.save}>
            <Text style={styles.saveText}>Save</Text>
          </PressScale>
        </View>
      ) : (
        <>
          <SheetRow
            label="Block every app in this folder"
            onPress={onToggleBlock}
            accessibilityState={{checked: !!folder.blocked}}
            right={<Toggle on={!!folder.blocked} />}
          />
          <SheetRow
            label="Rename"
            onPress={() => {
              setName(folder.name);
              setRenaming(true);
            }}
          />
          <SheetRow label="Delete folder (apps stay installed)" onPress={onDelete} />
        </>
      )}
    </BottomSheet>
  );
}

const makeStyles = c => StyleSheet.create({
  renameRow: {flexDirection: 'row', alignItems: 'center', gap: 10, paddingVertical: 8},
  input: {
    flex: 1,
    minHeight: 48,
    borderWidth: 2,
    borderColor: c.ink,
    borderRadius: 14,
    paddingHorizontal: 14,
    fontSize: 16,
    color: c.ink,
  },
  save: {
    minHeight: 48,
    paddingHorizontal: 18,
    borderRadius: 14,
    backgroundColor: c.ink,
    justifyContent: 'center',
  },
  saveText: {color: c.paper, fontSize: 15, fontWeight: '700'},
});
