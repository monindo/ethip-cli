// The second key of the session comes after the '#' of the address: the browser never sends it. It stays with this
// origin and this tab. The page then loads without a key in its address.
const key = window.location.hash.startsWith('#key=') ? window.location.hash.slice('#key='.length) : '';
if (key) {
  window.sessionStorage.setItem('key', key);
}
window.location.replace('/');
