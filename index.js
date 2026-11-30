import {AppRegistry} from 'react-native';
import App from './App';
import {initTelemetry} from './src/utils/telemetry';
import {name as appName} from './app.json';

initTelemetry();

AppRegistry.registerComponent(appName, () => App);
