# -*- coding: utf-8 -*-
import json

fixtures = []

# News (10)
for i in range(10):
    month = str(i + 1).zfill(2)
    fixtures.append({
        'model': 'main.news',
        'pk': i + 1,
        'fields': {
            'title': 'News ' + str(i + 1),
            'content': '<p>Content for news ' + str(i + 1) + '</p>',
            'published_at': '2025-' + month + '-15T10:00:00Z',
            'is_published': True,
            'image': '',
            'vk_video_url': '',
            'rutube_iframe': ''
        }
    })

# Support measures (10)
for i in range(10):
    month = str(i + 1).zfill(2)
    fixtures.append({
        'model': 'main.supportmeasure',
        'pk': i + 1,
        'fields': {
            'title': 'Support ' + str(i + 1),
            'description': '<p>Description for support ' + str(i + 1) + '</p>',
            'document': '',
            'created_at': '2025-' + month + '-15T10:00:00Z'
        }
    })

# Projects (10)
for i in range(10):
    month = str(i + 1).zfill(2)
    fixtures.append({
        'model': 'main.project',
        'pk': i + 1,
        'fields': {
            'title': 'Project ' + str(i + 1),
            'description': '<p>Description for project ' + str(i + 1) + '</p>',
            'start_date': '2025-' + month + '-01',
            'end_date': '2025-12-31',
            'is_active': True,
            'image': ''
        }
    })

# Events (10)
for i in range(10):
    month = str(i + 1).zfill(2)
    day = str(15 + i).zfill(2)
    fixtures.append({
        'model': 'main.event',
        'pk': i + 1,
        'fields': {
            'title': 'Event ' + str(i + 1),
            'description': '<p>Description for event ' + str(i + 1) + '</p>',
            'short_description': 'Short desc for event ' + str(i + 1),
            'start_date': '2025-' + month + '-' + day + 'T10:00:00Z',
            'end_date': '2025-' + month + '-' + day + 'T18:00:00Z',
            'registration_deadline': '2025-' + month + '-10T23:59:00Z',
            'location': 'Moscow',
            'address': 'Moscow, Russia',
            'max_participants': 100,
            'current_participants': 50,
            'status': 'published',
            'image': '',
            'rutube_iframe': '',
            'created_at': '2025-01-01T10:00:00Z',
            'updated_at': '2025-01-01T10:00:00Z'
        }
    })

with open('initial_data.json', 'w', encoding='utf-8') as f:
    json.dump(fixtures, f, ensure_ascii=False, indent=2)

print('Generated ' + str(len(fixtures)) + ' records')
