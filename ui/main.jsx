import React, { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import {
  Alert, AppBar, Box, Button, Card, CardContent, CircularProgress, Container, CssBaseline,
  InputAdornment, Stack, SvgIcon, TextField, ThemeProvider, Toolbar, Typography,
  createTheme, useMediaQuery,
} from '@mui/material';

const icon = (d) => (props) => <SvgIcon {...props}><path d={d} /></SvgIcon>;
const LinkIcon = icon('M3.9 12c0-1.71 1.39-3.1 3.1-3.1h4V7H7c-2.76 0-5 2.24-5 5s2.24 5 5 5h4v-1.9H7c-1.71 0-3.1-1.39-3.1-3.1zM8 13h8v-2H8v2zm9-6h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 3.1-3.1 3.1h-4V17h4c2.76 0 5-2.24 5-5s-2.24-5-5-5z');
const AppIcon = icon('M4 8h4V4H4v4zm6 12h4v-4h-4v4zm-6 0h4v-4H4v4zm0-6h4v-4H4v4zm6 0h4v-4h-4v4zm6-10v4h4V4h-4zm-6 4h4V4h-4v4zm6 6h4v-4h-4v4zm0 6h4v-4h-4v4z');
const SaveIcon = icon('M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z');

/** Completa "https://" y devuelve null si el link no es válido. */
function normalizeUrl(text) {
  let value = text.trim();
  if (!value || /\s/.test(value)) return null;
  if (!/^[a-z][a-z0-9+.-]*:\/\//i.test(value)) value = 'https://' + value;
  try {
    const url = new URL(value);
    const hostOk = url.hostname.includes('.') || url.hostname === 'localhost';
    return /^https?:$/.test(url.protocol) && hostOk ? url.href : null;
  } catch {
    return null;
  }
}

const load = (key) => { try { return localStorage.getItem(key) || ''; } catch { return ''; } };
const store = (key, value) => { try { localStorage.setItem(key, value); } catch { /* opcional */ } };

function App() {
  const dark = useMediaQuery('(prefers-color-scheme: dark)', { noSsr: true });
  const theme = createTheme({
    palette: {
      mode: dark ? 'dark' : 'light',
      primary: { main: dark ? '#d0bcff' : '#6750a4' },
      background: dark ? { default: '#141218', paper: '#211f26' } : { default: '#f7f2fa', paper: '#ffffff' },
    },
    shape: { borderRadius: 12 },
    components: { MuiButton: { styleOverrides: { root: { borderRadius: 999, textTransform: 'none' } } } },
  });
  const [url, setUrl] = useState(() => load('url'));
  const [name, setName] = useState(() => load('name'));
  const [tried, setTried] = useState(false);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);

  useEffect(() => { store('url', url); store('name', name); }, [url, name]);
  useEffect(() => {
    window.onApkResult = (r) => {
      setBusy(false);
      setResult(r.status === 'cancelled' ? null : r);
    };
  }, []);

  const finalUrl = normalizeUrl(url);
  const urlError = tried && !finalUrl;
  const nameError = tried && !name.trim();

  const submit = (event) => {
    event.preventDefault();
    setTried(true);
    setResult(null);
    if (!finalUrl || !name.trim()) return;
    document.activeElement?.blur();
    if (!window.Android) {
      setResult({ status: 'error', message: 'La generación solo funciona dentro de la app de Android.' });
      return;
    }
    setBusy(true);
    window.Android.generate(name.trim(), finalUrl);
  };

  const change = (setter) => (e) => { setter(e.target.value); setResult(null); };

  return (
    <ThemeProvider theme={theme}>
      <CssBaseline />
      <AppBar position="sticky" elevation={0} sx={{ bgcolor: dark ? '#211f26' : '#6750a4', backgroundImage: 'none' }}>
        <Toolbar><Typography variant="h6" component="h1">Web a APK</Typography></Toolbar>
      </AppBar>
      <Container maxWidth="sm" sx={{ py: 3, px: 2 }}>
        <Card elevation={1}>
          <CardContent sx={{ p: 3 }}>
            <Stack component="form" spacing={2.5} onSubmit={submit} noValidate>
              <Box>
                <Typography variant="h6">Nueva aplicación</Typography>
                <Typography variant="body2" color="text.secondary">
                  Convertí un sitio web en un APK.
                </Typography>
              </Box>
              <TextField
                label="Link de la app web" placeholder="ejemplo.com" type="url" value={url}
                onChange={change(setUrl)} disabled={busy} error={urlError}
                helperText={urlError ? 'Ingresá un link válido' : ' '}
                slotProps={{
                  input: { startAdornment: <InputAdornment position="start"><LinkIcon /></InputAdornment> },
                  htmlInput: { inputMode: 'url', autoCapitalize: 'none', autoCorrect: 'off', spellCheck: false, enterKeyHint: 'next' },
                }}
              />
              <TextField
                label="Nombre de la app" value={name} onChange={change(setName)} disabled={busy}
                error={nameError} helperText={nameError ? 'Ingresá un nombre' : `${name.length}/40`}
                slotProps={{
                  input: { startAdornment: <InputAdornment position="start"><AppIcon /></InputAdornment> },
                  htmlInput: { maxLength: 40, enterKeyHint: 'done' },
                }}
              />
              <Button
                type="submit" variant="contained" size="large" disabled={busy} disableElevation
                startIcon={busy ? <CircularProgress size={20} color="inherit" /> : <SaveIcon />}
              >
                {busy ? 'Generando…' : 'Generar APK'}
              </Button>
            </Stack>
          </CardContent>
        </Card>
        {result && (
          <Alert severity={result.status} sx={{ mt: 2 }} onClose={() => setResult(null)}>
            {result.status === 'success'
              ? `Se guardó "${result.message}". Abrilo desde tu gestor de archivos para instalarlo.`
              : result.message}
          </Alert>
        )}
      </Container>
    </ThemeProvider>
  );
}

createRoot(document.getElementById('root')).render(<App />);
