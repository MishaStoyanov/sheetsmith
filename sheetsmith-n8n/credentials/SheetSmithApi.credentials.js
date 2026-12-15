class SheetSmithApi {
  constructor() {
    this.name = 'sheetSmithApi';
    this.displayName = 'SheetSmith API';
    this.properties = [
      { displayName: 'URL', name: 'url', type: 'string', default: 'http://localhost:8090' },
      { displayName: 'API Key', name: 'apiKey', type: 'string', typeOptions: { password: true }, default: '',
        description: 'Created in SheetSmith under Settings > API keys' },
    ];
    this.authenticate = {
      type: 'generic',
      properties: { headers: { Authorization: '=Bearer {{$credentials.apiKey}}' } },
    };
    this.test = { request: { baseURL: '={{$credentials.url}}', url: '/api/recipes' } };
  }
}

module.exports = { SheetSmithApi };
