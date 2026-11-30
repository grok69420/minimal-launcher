import React from 'react';
import {View, Text, TouchableOpacity, StyleSheet} from 'react-native';
import {reportError} from '../utils/report';

// A crash in any screen must never leave the home screen blank: show a
// restart option instead of an empty launcher.
export default class ErrorBoundary extends React.Component {
  constructor(props) {
    super(props);
    this.state = {hasError: false};
    this.restart = this.restart.bind(this);
  }

  static getDerivedStateFromError() {
    return {hasError: true};
  }

  componentDidCatch(error) {
    reportError(error, 'render');
  }

  restart() {
    this.setState({hasError: false});
    if (this.props.onRestart) this.props.onRestart();
  }

  render() {
    if (!this.state.hasError) return this.props.children;
    return (
      <View style={styles.root}>
        <Text style={styles.title}>Something went wrong</Text>
        <Text style={styles.body}>
          Your blocked apps are still blocked. Restart the launcher to continue.
        </Text>
        <TouchableOpacity
          accessibilityRole="button"
          style={styles.btn}
          onPress={this.restart}>
          <Text style={styles.btnText}>Restart launcher</Text>
        </TouchableOpacity>
      </View>
    );
  }
}

const styles = StyleSheet.create({
  root: {
    flex: 1,
    justifyContent: 'center',
    padding: 32,
    backgroundColor: '#141414',
  },
  title: {color: '#FFFFFF', fontSize: 28, fontWeight: '700'},
  body: {color: '#D0D0D0', fontSize: 16, lineHeight: 23, marginTop: 12},
  btn: {
    marginTop: 32,
    minHeight: 52,
    borderRadius: 16,
    backgroundColor: '#FF5A1F',
    alignItems: 'center',
    justifyContent: 'center',
  },
  btnText: {color: '#141414', fontSize: 17, fontWeight: '700'},
});
