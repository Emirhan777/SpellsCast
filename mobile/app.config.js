module.exports = ({ config }) => {
  if (process.env.SPELLSCAST_CLASSROOM !== '1') return config;
  return {
    ...config,
    version: '1.2.6',
    plugins: [...config.plugins, ['expo-build-properties', {
      android: { usesCleartextTraffic: true },
    }]],
  };
};
