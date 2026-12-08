import { useEffect, useState } from 'react';
import { Field, Form, Notice } from '../components/ui';
import { useSession } from '../session';

export function SignIn() {
  const { t, lang, setLang, signIn } = useSession();
  const [token, setToken] = useState('');
  const [bad, setBad] = useState(false);
  const [ended] = useState(() => sessionStorage.getItem('medisentria.notice') === 'sessionEnded');
  useEffect(() => { sessionStorage.removeItem('medisentria.notice'); }, []);
  return (
    <main className="signin">
      <div className="card">
        <div className="lang" role="group" aria-label={t('language')}>
          {(['en', 'fr'] as const).map((l) => <button key={l} lang={l} className={`btn small${lang === l ? ' active' : ''}`} aria-pressed={lang === l} onClick={() => setLang(l)}>{l.toUpperCase()}</button>)}
        </div>
        <h1>{t('appName')}</h1>
        <h2>{t('signInTitle')}</h2>
        <p className="muted">{t('signInHelp')}</p>
        <Form busy={false} submitLabel={t('signIn')} onSubmit={() => setBad(!signIn(token))}>
          <Field label={t('token')}>{(id) => <textarea id={id} rows={4} value={token} onChange={(e) => setToken(e.target.value)} autoComplete="off" spellCheck={false} required />}</Field>
        </Form>
        {ended && <Notice kind="info">{t('sessionEnded')}</Notice>}
        {bad && <Notice kind="error">{t('invalidToken')}</Notice>}
      </div>
    </main>
  );
}
