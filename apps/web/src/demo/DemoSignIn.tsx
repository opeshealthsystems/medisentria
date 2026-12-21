import { useSession } from '../session';
import { PERSONAS, demoToken } from './personas';

const TEXT = {
  en: { title: 'Demonstration sign-in', lead: 'This is a labelled synthetic demonstration. Choose who to view the app as. No real account is used and nothing is saved.', as: 'Continue as' },
  fr: { title: 'Connexion de démonstration', lead: 'Ceci est une démonstration synthétique. Choisissez la personne dont vous voulez voir la vue. Aucun compte réel n’est utilisé et rien n’est enregistré.', as: 'Continuer en tant que' },
};

export default function DemoSignIn() {
  const { lang, signIn } = useSession();
  const x = TEXT[lang];
  return (
    <section className="demo-signin" aria-labelledby="demo-signin-title">
      <h2 id="demo-signin-title">{x.title}</h2>
      <p className="auth-lead">{x.lead}</p>
      {PERSONAS.map((p) => <button key={p.id} type="button" className="btn" onClick={() => signIn(demoToken(p))}>{x.as} {lang === 'fr' ? p.fr : p.en}</button>)}
    </section>
  );
}
