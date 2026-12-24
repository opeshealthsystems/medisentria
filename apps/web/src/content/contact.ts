// The closing call to action on the pages for countries. This website collects nothing: enquiries go to the contact page of
// Opes Health Systems, the publisher, whose website every footer already links to.
import type { Bi } from './bi';

export const ENQUIRY_URL: Bi = { en: 'https://opeshealthsystems.com/en/contact', fr: 'https://opeshealthsystems.com/fr/contact' };

export const CONTACT: Record<'title' | 'body' | 'button' | 'note' | 'readyTitle' | 'demo', Bi> & { ready: Bi[] } = {
  title: { en: 'Start a conversation with us', fr: 'Engagez la discussion avec nous' },
  body: { en: 'Opes Health Systems publishes MEDISENTRIA and will work through the deployment with you. The best first step is a look at the demonstration, followed by a discussion of your first scope.', fr: 'Opes Health Systems édite MEDISENTRIA et mènera le déploiement avec vous. La meilleure façon de commencer est de découvrir la démonstration, puis de discuter de votre premier périmètre.' },
  button: { en: 'Contact Opes Health Systems', fr: 'Contacter Opes Health Systems' },
  note: { en: 'Opens the Opes Health Systems website. This website collects nothing.', fr: 'Ouvre le site d’Opes Health Systems. Le présent site ne collecte rien.' },
  readyTitle: { en: 'What to have ready', fr: 'Ce qu’il faut préparer' },
  demo: { en: 'Sign in', fr: 'Se connecter' },
  ready: [
    { en: 'The organisation that would be responsible for the data', fr: 'L’organisme qui serait responsable des données' },
    { en: 'The diseases and districts that would come first', fr: 'Les maladies et les districts qui viendraient en premier' },
    { en: 'The systems that must be connected, and who owns them', fr: 'Les systèmes à connecter, et leurs propriétaires' },
    { en: 'Where data and backups may be stored', fr: 'Les lieux où les données et les sauvegardes peuvent être stockées' },
    { en: 'The type of licence you have in mind', fr: 'Le type de licence que vous envisagez' },
  ],
};
