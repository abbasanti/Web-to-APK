import React, { useEffect, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import {
  Alert, AppBar, Avatar, Box, Button, Card, CardContent, CircularProgress, Container, CssBaseline,
  IconButton, InputAdornment, Stack, SvgIcon, TextField, ThemeProvider, ToggleButton, ToggleButtonGroup, Toolbar, Typography,
  createTheme, useMediaQuery,
} from '@mui/material';

const icon = (d) => (props) => <SvgIcon {...props}><path d={d} /></SvgIcon>;
const LinkIcon = icon('M3.9 12c0-1.71 1.39-3.1 3.1-3.1h4V7H7c-2.76 0-5 2.24-5 5s2.24 5 5 5h4v-1.9H7c-1.71 0-3.1-1.39-3.1-3.1zM8 13h8v-2H8v2zm9-6h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 3.1-3.1 3.1h-4V17h4c2.76 0 5-2.24 5-5s-2.24-5-5-5z');
const AppIcon = icon('M4 8h4V4H4v4zm6 12h4v-4h-4v4zm-6 0h4v-4H4v4zm0-6h4v-4H4v4zm6 0h4v-4h-4v4zm6-10v4h4V4h-4zm-6 4h4V4h-4v4zm6 6h4v-4h-4v4zm0 6h4v-4h-4v4z');
const SaveIcon = icon('M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z');

const UpdateIcon = icon('M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z');

const NAVIGATIONS = {
  default: ['Predeterminada', 'Sin puntero ni script: se usa la navegación propia de la página.'],
  pointer: ['Con puntero', 'Un puntero que se mueve con las flechas y hace clic con OK.'],
  js: ['Integrada', 'Se inyecta JavaScript para saltar entre botones y enlaces con las flechas.'],
};

/** Grupo de opciones excluyentes con su título y una ayuda opcional. */
function Choice({ id, label, value, options, onChange, disabled, help }) {
  return (
    <Box>
      <Typography variant="subtitle2" id={id} sx={{ mb: 1 }}>{label}</Typography>
      <ToggleButtonGroup
        exclusive fullWidth size="small" color="primary" value={value} disabled={disabled} aria-labelledby={id}
        onChange={(e, next) => { if (next) onChange(next); }}
        sx={{ '& .MuiToggleButton-root': { textTransform: 'none' } }}
      >
        {options.map(([key, text]) => <ToggleButton key={key} value={key}>{text}</ToggleButton>)}
      </ToggleButtonGroup>
      {help && <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{help}</Typography>}
    </Box>
  );
}

const MAX_GIF = 5 * 1024 * 1024;

const readDataUrl = (file) => new Promise((resolve, reject) => {
  const reader = new FileReader();
  reader.onload = () => resolve(reader.result);
  reader.onerror = () => reject(reader.error);
  reader.readAsDataURL(file);
});

const appInfo = () => { try { return JSON.parse(window.Android.getInfo()); } catch { return {}; } };

const PhotoIcon = icon('M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z');

/** Recorta la imagen al centro y la reduce a un PNG de 192 px (data URL). */
function toIcon(file) {
  return new Promise((resolve, reject) => {
    const source = URL.createObjectURL(file);
    const image = new Image();
    const fail = () => { URL.revokeObjectURL(source); reject(new Error('imagen no válida')); };
    image.onerror = fail;
    image.onload = () => {
      const side = Math.min(image.naturalWidth, image.naturalHeight);
      if (!side) return fail();
      const canvas = document.createElement('canvas');
      canvas.width = canvas.height = 192;
      const context = canvas.getContext('2d');
      context.imageSmoothingQuality = 'high';
      context.drawImage(image, (image.naturalWidth - side) / 2, (image.naturalHeight - side) / 2,
        side, side, 0, 0, 192, 192);
      URL.revokeObjectURL(source);
      resolve(canvas.toDataURL('image/png'));
    };
    image.src = source;
  });
}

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
  const [logoSource, setLogoSource] = useState(() => load('logoSource') || 'site');
  const [photo, setPhoto] = useState(() => load('photo'));
  const [photoFailed, setPhotoFailed] = useState(false);
  const [device, setDevice] = useState(() => load('device') || 'mobile');
  const [navigation, setNavigation] = useState(() => load('navigation') || 'default');
  const [loadingType, setLoadingType] = useState('default');
  const [gif, setGif] = useState(''); // no se guarda: es demasiado grande para localStorage
  const [gifError, setGifError] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);
  const [info] = useState(appInfo);
  const [update, setUpdate] = useState(null);
  const [checking, setChecking] = useState(false);
  const manualCheck = useRef(false);

  useEffect(() => {
    window.onUpdateResult = (r) => {
      setChecking(false);
      // La búsqueda automática solo avisa si hay algo nuevo.
      if (r.status === 'available' || manualCheck.current) setUpdate(r);
    };
    if (info.updates) window.Android.checkUpdate();
  }, [info]);

  const checkUpdate = () => {
    manualCheck.current = true;
    setUpdate(null);
    setChecking(true);
    window.Android.checkUpdate();
  };

  useEffect(() => {
    store('url', url); store('name', name); store('logoSource', logoSource); store('photo', photo);
    store('device', device); store('navigation', navigation);
  }, [url, name, logoSource, photo, device, navigation]);
  useEffect(() => {
    window.onApkResult = (r) => {
      setBusy(false);
      setResult(r.status === 'cancelled' ? null : r);
    };
  }, []);

  const finalUrl = normalizeUrl(url);
  const urlError = tried && !finalUrl;
  const nameError = tried && !name.trim();

  const usePhoto = logoSource === 'photo';
  const photoError = usePhoto && (photoFailed || (tried && !photo));

  const pickPhoto = async (event) => {
    const file = event.target.files[0];
    event.target.value = ''; // permite volver a elegir el mismo archivo
    if (!file) return;
    setResult(null);
    try {
      setPhoto(await toIcon(file));
      setPhotoFailed(false);
    } catch {
      setPhotoFailed(true);
    }
  };

  const useGif = loadingType === 'gif';
  const gifMessage = gifError || (useGif && tried && !gif ? 'Elegí un GIF' : '');

  const pickGif = async (event) => {
    const file = event.target.files[0];
    event.target.value = '';
    if (!file) return;
    setResult(null);
    if (file.size > MAX_GIF) return setGifError('El GIF no puede pesar más de 5 MB.');
    try {
      const data = await readDataUrl(file);
      if (!data.split(',')[1]?.startsWith('R0lGOD')) return setGifError('Ese archivo no es un GIF.');
      setGif(data);
      setGifError('');
    } catch {
      setGifError('No se pudo leer ese archivo.');
    }
  };

  const submit = (event) => {
    event.preventDefault();
    setTried(true);
    setResult(null);
    if (!finalUrl || !name.trim() || (usePhoto && !photo) || (useGif && !gif)) return;
    document.activeElement?.blur();
    if (!window.Android) {
      setResult({ status: 'error', message: 'La generación solo funciona dentro de la app de Android.' });
      return;
    }
    setBusy(true);
    window.Android.generate(name.trim(), finalUrl, usePhoto ? photo.split(',')[1] : '',
      device === 'tv', navigation, useGif ? gif.split(',')[1] : '');
  };

  const change = (setter) => (e) => { setter(e.target.value); setResult(null); };

  return (
    <ThemeProvider theme={theme}>
      <CssBaseline />
      <AppBar position="sticky" elevation={0} sx={{ bgcolor: dark ? '#211f26' : '#6750a4', backgroundImage: 'none' }}>
        <Toolbar>
          <Typography variant="h6" component="h1" sx={{ flexGrow: 1 }}>Web a APK</Typography>
          {info.updates && (
            <IconButton color="inherit" edge="end" aria-label="Buscar actualizaciones" onClick={checkUpdate} disabled={checking}>
              {checking ? <CircularProgress size={24} color="inherit" /> : <UpdateIcon />}
            </IconButton>
          )}
        </Toolbar>
      </AppBar>
      <Container maxWidth="sm" sx={{ py: 3, px: 2 }}>
        {update && (
          <Alert
            severity={{ available: 'info', current: 'success', error: 'warning' }[update.status]}
            sx={{ mb: 2, alignItems: 'center' }}
            {...(update.status === 'available'
              ? { action: <Button color="inherit" onClick={() => window.Android.downloadUpdate()}>Descargar</Button> }
              : { onClose: () => setUpdate(null) })}
          >
            {update.status === 'available' && `Hay una versión nueva: ${update.name}. Descargala e instalala sobre esta.`}
            {update.status === 'current' && 'Ya tenés la última versión.'}
            {update.status === 'error' && update.message}
          </Alert>
        )}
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
              <Choice
                id="device-label" label="Crear APK para" value={device} disabled={busy}
                options={[['mobile', 'Móvil o tablet'], ['tv', 'TV']]}
                onChange={(value) => { setDevice(value); setResult(null); }}
              />
              {device === 'tv' && (
                <Choice
                  id="navigation-label" label="Navegación en la TV" value={navigation} disabled={busy}
                  options={Object.entries(NAVIGATIONS).map(([key, [text]]) => [key, text])}
                  onChange={(value) => { setNavigation(value); setResult(null); }}
                  help={NAVIGATIONS[navigation]?.[1]}
                />
              )}
              <Box>
                <Choice
                  id="loading-label" label="Pantalla de carga" value={loadingType} disabled={busy}
                  options={[['default', 'Predeterminada'], ['gif', 'GIF propio']]}
                  onChange={(value) => { setLoadingType(value); setGifError(''); setResult(null); }}
                  help={useGif ? '' : 'Muestra el logo, el nombre y un indicador de carga.'}
                />
                {useGif && (
                  <Stack direction="row" spacing={2} sx={{ mt: 2, alignItems: 'center' }}>
                    {gif && <Box component="img" src={gif} alt="GIF elegido" sx={{ width: 96, height: 64, objectFit: 'contain' }} />}
                    <Button component="label" variant="outlined" disabled={busy}>
                      {gif ? 'Cambiar GIF' : 'Elegir GIF'}
                      <input type="file" accept="image/gif" hidden onChange={pickGif} />
                    </Button>
                  </Stack>
                )}
                {useGif && gifMessage && (
                  <Typography variant="caption" color="error" component="p" role="alert" sx={{ mt: 1 }}>
                    {gifMessage}
                  </Typography>
                )}
              </Box>
              <Box>
                <Typography variant="subtitle2" id="logo-label" sx={{ mb: 1 }}>Logo de la app</Typography>
                <ToggleButtonGroup
                  exclusive fullWidth size="small" color="primary" value={logoSource} disabled={busy}
                  aria-labelledby="logo-label"
                  onChange={(e, value) => { if (value) { setLogoSource(value); setPhotoFailed(false); setResult(null); } }}
                  sx={{ '& .MuiToggleButton-root': { textTransform: 'none' } }}
                >
                  <ToggleButton value="site">Del sitio web</ToggleButton>
                  <ToggleButton value="photo">Una foto</ToggleButton>
                </ToggleButtonGroup>
                {usePhoto ? (
                  <Stack direction="row" spacing={2} sx={{ mt: 2, alignItems: 'center' }}>
                    <Avatar variant="rounded" src={photo || undefined} alt="Logo elegido" sx={{ width: 64, height: 64 }}>
                      <PhotoIcon />
                    </Avatar>
                    <Button component="label" variant="outlined" disabled={busy}>
                      {photo ? 'Cambiar foto' : 'Elegir foto'}
                      <input type="file" accept="image/*" hidden onChange={pickPhoto} />
                    </Button>
                  </Stack>
                ) : (
                  <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                    Se busca automáticamente al generar el APK.
                  </Typography>
                )}
                {photoError && (
                  <Typography variant="caption" color="error" component="p" role="alert" sx={{ mt: 1 }}>
                    {photoFailed ? 'No se pudo leer esa imagen. Probá con un JPG o PNG.' : 'Elegí una foto'}
                  </Typography>
                )}
              </Box>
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
                + (result.logo === false ? ' No se encontró un logo compatible, así que lleva la inicial del nombre.' : '')
              : result.message}
          </Alert>
        )}
        {info.version && (
          <Typography variant="caption" color="text.secondary" component="p" align="center" sx={{ mt: 3 }}>
            Versión {info.version}
          </Typography>
        )}
      </Container>
    </ThemeProvider>
  );
}

createRoot(document.getElementById('root')).render(<App />);
