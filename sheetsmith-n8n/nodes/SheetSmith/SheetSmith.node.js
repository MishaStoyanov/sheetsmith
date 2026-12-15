class SheetSmith {
  constructor() {
    const show = (operation) => ({ show: { operation } });
    this.description = {
      displayName: 'SheetSmith',
      name: 'sheetSmith',
      group: ['transform'],
      version: 1,
      subtitle: '={{$parameter["operation"]}}',
      description: 'Apply a saved SheetSmith recipe to an Excel file, or check the file for problems',
      defaults: { name: 'SheetSmith' },
      inputs: ['main'],
      outputs: ['main'],
      credentials: [{ name: 'sheetSmithApi', required: true }],
      properties: [
        { displayName: 'Operation', name: 'operation', type: 'options', noDataExpression: true, default: 'applyRecipe',
          options: [
            { name: 'Apply Recipe', value: 'applyRecipe', action: 'Apply a recipe to a file' },
            { name: 'Check File', value: 'check', action: 'Check a file for problems' },
          ] },
        { displayName: 'Recipe ID', name: 'recipeId', type: 'number', default: 1, required: true,
          displayOptions: show(['applyRecipe']) },
        { displayName: 'Input Binary Field', name: 'binaryProperty', type: 'string', default: 'data', required: true,
          description: 'The field holding the .xlsx file' },
      ],
    };
  }

  async execute() {
    const items = this.getInputData();
    const { url } = await this.getCredentials('sheetSmithApi');
    const base = `${String(url).replace(/\/+$/, '')}/api`;
    const call = (options) => this.helpers.httpRequestWithAuthentication.call(this, 'sheetSmithApi', options);
    const out = [];
    for (let i = 0; i < items.length; i++) {
      try {
        const field = this.getNodeParameter('binaryProperty', i);
        const info = this.helpers.assertBinaryData(i, field);
        const body = new FormData();
        body.append('file', new Blob([await this.helpers.getBinaryDataBuffer(i, field)]), info.fileName || 'input.xlsx');
        if (this.getNodeParameter('operation', i) === 'check') {
          const { sessionId } = await call({ method: 'POST', url: `${base}/chat/sessions`, body, json: true });
          const data = await call({ url: `${base}/chat/sessions/${sessionId}/health`, json: true });
          const formulas = await call({ url: `${base}/chat/sessions/${sessionId}/formulas`, json: true });
          out.push({ json: { data, formulas: formulas.findings }, binary: items[i].binary, pairedItem: { item: i } });
        } else {
          const id = this.getNodeParameter('recipeId', i);
          const res = await call({ method: 'POST', url: `${base}/recipes/${id}/run`, body,
            encoding: 'arraybuffer', returnFullResponse: true });
          out.push({
            json: { status: res.headers['x-sheetsmith-status'], failedSteps: Number(res.headers['x-sheetsmith-failed'] || 0) },
            binary: { [field]: await this.helpers.prepareBinaryData(Buffer.from(res.body), info.fileName,
              'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet') },
            pairedItem: { item: i },
          });
        }
      } catch (error) {
        if (!this.continueOnFail()) throw error;
        out.push({ json: { error: error.message }, pairedItem: { item: i } });
      }
    }
    return [out];
  }
}

module.exports = { SheetSmith };
