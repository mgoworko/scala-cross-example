const logElement = document.getElementById('log');
for (const level of ['debug', 'log', 'info', 'warn', 'error']) {
  const original = console[level].bind(console);
  console[level] = (...args) => {
    original(...args);
    logElement.textContent += `${args.join(' ')}\n`;
  };
}

// Exceptions of Scala are objects of WebAssembly, only their own methods know what happened
function describe(error) {
  if (error instanceof Error) return error.stack;
  try {
    return String(error?.toString?.() ?? error);
  } catch {
    return Object.prototype.toString.call(error);
  }
}
window.addEventListener('error', event => console.error(`Error: ${describe(event.error ?? event.message)}`));
window.addEventListener('unhandledrejection', event => console.error(`Unhandled: ${describe(event.reason)}`));

try {
  await import('./js/main.js');
} catch (error) {
  console.error(`The application failed to start: ${describe(error)}`);
}
