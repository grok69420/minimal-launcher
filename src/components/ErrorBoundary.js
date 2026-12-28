import React from 'react';
import {View, Text, TouchableOpacity, StyleSheet} from 'react-native';
import {reportError} from '../utils/report';
import {button, buttonText, colors, GUTTER, TITLE_FONT} from '../theme';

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
        <Text style={styles.title}>This screen stopped working</Text>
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
  root: {flex: 1, justifyContent: 'center', padding: GUTTER, backgroundColor: colors.bg},
  title: {color: colors.text, fontFamily: TITLE_FONT, fontSize: 28},
  body: {color: colors.dim, fontSize: 16, lineHeight: 24, marginTop: 14},
  btn: {...button, marginTop: 40},
  btnText: buttonText,
});
